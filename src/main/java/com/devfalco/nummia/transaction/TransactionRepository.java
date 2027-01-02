package com.devfalco.nummia.transaction;

import com.devfalco.nummia.household.PersonFilter;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TransactionRepository extends JpaRepository<Transaction, UUID>, JpaSpecificationExecutor<Transaction> {

    /**
     * O mesmo que {@link Transaction#isOutsideTotals()}, para as consultas: vale o que a pessoa disse;
     * se ninguém disse, a receita de investimentos e tudo da corretora ficam fora.
     */
    String OUTSIDE_TOTALS = " " + """
            coalesce(t.ownMoney, case
                when t.type = com.devfalco.nummia.transaction.TransactionType.TRANSFER then false
                when t.account.type = com.devfalco.nummia.account.AccountType.INVESTMENT then true
                when t.type <> com.devfalco.nummia.transaction.TransactionType.INCOME then false
                when exists (select 1 from Category ic where ic = t.category
                    and lower(ic.name) = '""" + Transaction.INVESTMENT_CATEGORY + "') then true else false end)";

    @EntityGraph(attributePaths = {"account", "destinationAccount", "category"})
    Optional<Transaction> findByIdAndUserId(UUID id, UUID userId);

    boolean existsByCategoryId(UUID categoryId);

    boolean existsByAccountIdOrDestinationAccountId(UUID accountId, UUID destinationAccountId);

    /** Soma com sinal (receita +, despesa -, transferência enviada -) agrupada pela conta de origem. */
    @Query("""
            select t.account.id, sum(case
                when t.type = com.devfalco.nummia.transaction.TransactionType.INCOME then t.amount
                else -t.amount end)
            from Transaction t
            where t.userId = :userId and t.date <= :until
            group by t.account.id""")
    List<Object[]> signedTotalsByAccount(UUID userId, LocalDate until);

    /** Transferências recebidas agrupadas pela conta de destino. */
    @Query("""
            select t.destinationAccount.id, sum(t.amount)
            from Transaction t
            where t.userId = :userId and t.type = com.devfalco.nummia.transaction.TransactionType.TRANSFER
              and t.date <= :until
            group by t.destinationAccount.id""")
    List<Object[]> incomingTransfersByAccount(UUID userId, LocalDate until);

    @Query("""
            select coalesce(sum(t.amount), 0) from Transaction t
            where t.userId = :userId and t.type = :type and t.date between :from and :to
              and """ + OUTSIDE_TOTALS + """
               = false
              and (:#{#who.all()} = true or (:#{#who.shared()} = true and t.personId is null)
                   or t.personId = :#{#who.id()})""")
    BigDecimal sumByType(UUID userId, TransactionType type, LocalDate from, LocalDate to, PersonFilter who);

    default BigDecimal sumByType(UUID userId, TransactionType type, LocalDate from, LocalDate to) {
        return sumByType(userId, type, from, to, PersonFilter.ALL);
    }

    @Query("""
            select new com.devfalco.nummia.transaction.CategoryTotal(c.id, c.name, c.color, c.icon, sum(t.amount))
            from Transaction t join t.category c
            where t.userId = :userId and t.type = :type and t.date between :from and :to
              and """ + OUTSIDE_TOTALS + """
               = false
              and (:#{#who.all()} = true or (:#{#who.shared()} = true and t.personId is null)
                   or t.personId = :#{#who.id()})
            group by c.id, c.name, c.color, c.icon
            order by sum(t.amount) desc""")
    List<CategoryTotal> totalsByCategory(UUID userId, TransactionType type, LocalDate from, LocalDate to, PersonFilter who);

    default List<CategoryTotal> totalsByCategory(UUID userId, TransactionType type, LocalDate from, LocalDate to) {
        return totalsByCategory(userId, type, from, to, PersonFilter.ALL);
    }

    @Query("""
            select coalesce(sum(t.amount), 0) from Transaction t
            where t.userId = :userId and t.category.id = :categoryId
              and t.type = com.devfalco.nummia.transaction.TransactionType.EXPENSE
              and """ + OUTSIDE_TOTALS + """
               = false
              and t.date between :from and :to""")
    BigDecimal sumExpensesByCategory(UUID userId, UUID categoryId, LocalDate from, LocalDate to);

    /** Totais mensais: [ano, mês, tipo, soma]. */
    @Query("""
            select year(t.date), month(t.date), t.type, sum(t.amount)
            from Transaction t
            where t.userId = :userId and t.type <> com.devfalco.nummia.transaction.TransactionType.TRANSFER
              and t.date between :from and :to
              and """ + OUTSIDE_TOTALS + """
               = false
              and (:#{#who.all()} = true or (:#{#who.shared()} = true and t.personId is null)
                   or t.personId = :#{#who.id()})
            group by year(t.date), month(t.date), t.type""")
    List<Object[]> monthlyTotals(UUID userId, LocalDate from, LocalDate to, PersonFilter who);

    /** O que ficou fora das receitas e despesas: dinheiro que só mudou de lugar e receita de investimentos. */
    @Query("""
            select coalesce(sum(t.amount), 0) from Transaction t
            where t.userId = :userId and t.type = :type and t.date between :from and :to
              and """ + OUTSIDE_TOTALS + """
               = true
              and (:#{#who.all()} = true or (:#{#who.shared()} = true and t.personId is null)
                   or t.personId = :#{#who.id()})""")
    BigDecimal sumOwnMoney(UUID userId, TransactionType type, LocalDate from, LocalDate to, PersonFilter who);

    /** Receitas e despesas nos totais que ninguém disse ainda se são dinheiro próprio, das mais recentes às antigas. */
    @EntityGraph(attributePaths = {"account"})
    @Query("""
            select t from Transaction t
            where t.userId = :userId and t.ownMoney is null
              and """ + OUTSIDE_TOTALS + """
               = false
              and t.type <> com.devfalco.nummia.transaction.TransactionType.TRANSFER
            order by t.date desc, t.createdAt desc""")
    List<Transaction> findOwnMoneyUndecided(UUID userId, Pageable pageable);

    @EntityGraph(attributePaths = {"account", "category"})
    @Query("""
            select t from Transaction t
            where t.userId = :userId and t.type = :type and t.date between :from and :to
              and """ + OUTSIDE_TOTALS + """
               = false
            order by t.date desc""")
    List<Transaction> findByTypeAndPeriod(UUID userId, TransactionType type, LocalDate from, LocalDate to);

    @EntityGraph(attributePaths = {"account", "destinationAccount", "category"})
    /** Mais recentes do dia a dia (ver TransactionFilter.daily) no período; parcelas futuras ficam de fora. */
    @Query("""
            select t from Transaction t where t.userId = :userId and t.date between :from and :until
              and """ + OUTSIDE_TOTALS + """
               = false
              and (t.type <> com.devfalco.nummia.transaction.TransactionType.TRANSFER
                   or t.account.type <> com.devfalco.nummia.account.AccountType.INVESTMENT
                   and not exists (select 1 from FinancialAccount d where d = t.destinationAccount
                       and d.type = com.devfalco.nummia.account.AccountType.INVESTMENT))
              and (:#{#who.all()} = true or (:#{#who.shared()} = true and t.personId is null)
                   or t.personId = :#{#who.id()})
            order by t.date desc, t.createdAt desc""")
    List<Transaction> findRecent(UUID userId, LocalDate from, LocalDate until, PersonFilter who, Pageable pageable);

    List<Transaction> findByUserIdAndInstallmentGroup(UUID userId, UUID installmentGroup);

    /** Movimentações de um cartão no período da fatura, da mais antiga para a mais recente. */
    @EntityGraph(attributePaths = {"account", "destinationAccount", "category"})
    @Query("""
            select t from Transaction t
            where t.userId = :userId and (t.account.id = :accountId or t.destinationAccount.id = :accountId)
              and t.date between :from and :to
            order by t.date, t.createdAt""")
    List<Transaction> findForInvoice(UUID userId, UUID accountId, LocalDate from, LocalDate to);

    /** Soma das despesas (menos estornos) de um cartão no período: [total]. */
    @Query("""
            select coalesce(sum(case
                when t.type = com.devfalco.nummia.transaction.TransactionType.EXPENSE then t.amount
                when t.type = com.devfalco.nummia.transaction.TransactionType.INCOME then -t.amount
                else 0 end), 0)
            from Transaction t
            where t.userId = :userId and t.account.id = :accountId and t.date between :from and :to""")
    BigDecimal invoiceTotal(UUID userId, UUID accountId, LocalDate from, LocalDate to);

    /** Como {@link #invoiceTotal}, por dia e para todos os cartões de uma vez: [conta, data, total]. */
    @Query("""
            select t.account.id, t.date, sum(case
                when t.type = com.devfalco.nummia.transaction.TransactionType.EXPENSE then t.amount
                when t.type = com.devfalco.nummia.transaction.TransactionType.INCOME then -t.amount
                else 0 end)
            from Transaction t
            where t.userId = :userId and t.date >= :from
              and t.account.type = com.devfalco.nummia.account.AccountType.CREDIT_CARD
            group by t.account.id, t.date""")
    List<Object[]> cardTotalsByDay(UUID userId, LocalDate from);

    @EntityGraph(attributePaths = {"category"})
    @Query("""
            select t from Transaction t
            where t.userId = :userId and t.recurring = true
              and t.type = com.devfalco.nummia.transaction.TransactionType.EXPENSE
              and t.date between :from and :to""")
    List<Transaction> findRecurringExpenses(UUID userId, LocalDate from, LocalDate to);

    /** Movimentações de uma conta no período (para achar lançamentos já cadastrados ao importar). */
    @Query("""
            select t from Transaction t
            where t.userId = :userId and t.account.id = :accountId and t.date between :from and :to""")
    List<Transaction> findByAccountAndPeriod(UUID userId, UUID accountId, LocalDate from, LocalDate to);

    /** Transferências que saem ou entram em uma conta no período. */
    @EntityGraph(attributePaths = {"account", "destinationAccount"})
    @Query("""
            select t from Transaction t
            where t.userId = :userId and t.type = com.devfalco.nummia.transaction.TransactionType.TRANSFER
              and (t.account.id = :accountId or t.destinationAccount.id = :accountId)
              and t.date between :from and :to
            order by t.date desc, t.createdAt desc""")
    List<Transaction> findTransfers(UUID userId, UUID accountId, LocalDate from, LocalDate to);

    /** Dia do último lançamento da conta até a data (parcelas futuras ficam de fora). */
    @Query("""
            select max(t.date) from Transaction t
            where t.userId = :userId and t.date <= :until
              and (t.account.id = :accountId or t.destinationAccount.id = :accountId)""")
    Optional<LocalDate> findLastDate(UUID userId, UUID accountId, LocalDate until);

    /** Receitas ou despesas de um valor exato no período, em qualquer conta. */
    @EntityGraph(attributePaths = {"account", "category"})
    @Query("""
            select t from Transaction t
            where t.userId = :userId and t.type = :type and t.amount = :amount and t.date between :from and :to
            order by t.date""")
    List<Transaction> findByAmountAndPeriod(UUID userId, TransactionType type, BigDecimal amount,
                                            LocalDate from, LocalDate to);

    /** Receitas ou despesas de um valor aproximado no período, em qualquer conta. */
    @EntityGraph(attributePaths = {"account"})
    @Query("""
            select t from Transaction t
            where t.userId = :userId and t.type = :type and t.amount between :min and :max
              and t.date between :from and :to
            order by t.date""")
    List<Transaction> findByAmountRangeAndPeriod(UUID userId, TransactionType type, BigDecimal min, BigDecimal max,
                                                 LocalDate from, LocalDate to);

    /** Receitas e despesas mais recentes com categoria (para sugerir categorias ao importar). */
    @EntityGraph(attributePaths = {"category"})
    @Query("""
            select t from Transaction t
            where t.userId = :userId and t.category is not null
            order by t.date desc, t.createdAt desc""")
    List<Transaction> findCategorized(UUID userId, Pageable pageable);

    /** Séries recorrentes com lançamento vencido (até a data informada). */
    @Query("select t.id from Transaction t where t.nextOccurrence <= :date")
    List<UUID> findDueRecurringIds(LocalDate date);

    /** Despesas recorrentes que serão lançadas no período (para lembrar o usuário antes). */
    @Query("""
            select t from Transaction t
            where t.userId = :userId and t.nextOccurrence between :from and :to
              and t.type = com.devfalco.nummia.transaction.TransactionType.EXPENSE""")
    List<Transaction> findUpcomingRecurringExpenses(UUID userId, LocalDate from, LocalDate to);
}

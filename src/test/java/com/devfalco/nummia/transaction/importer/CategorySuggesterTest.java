package com.devfalco.nummia.transaction.importer;

import com.devfalco.nummia.category.Category;
import com.devfalco.nummia.category.CategoryType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CategorySuggesterTest {

    private final List<Category> categories = new ArrayList<>();
    private final CategorySuggester suggester;

    CategorySuggesterTest() {
        for (String n : List.of("Outras despesas", "Moradia", "Alimentação", "Transporte", "Saúde", "Educação", "Lazer",
                "Compras", "Assinaturas", "Contas e serviços")) add(CategoryType.EXPENSE, n);
        for (String n : List.of("Outras receitas", "Salário", "Investimentos")) add(CategoryType.INCOME, n);
        suggester = new CategorySuggester(categories, Map.of());
    }

    @ParameterizedTest
    @CsvSource({
            "Mercado Livre, Compras", "MERCADOLIVRE*LOJA, Compras", "Mercado Pago, Outras despesas",
            "MERCADOPAGO *FULANO, Outras despesas", "Supermercado Sol, Alimentação", "Mercado do Zé, Alimentação",
            "Pagamento de Impostos, Contas e serviços", "Auto Posto Sol, Transporte", "AUTOPOSTO LUA, Transporte",
            "Pix enviado - Camila Souza, Outras despesas", "Amil Saúde, Saúde", "Praia Hotel, Lazer",
            "DROGA RAIA 123, Saúde", "Condomínio Jardim, Moradia", "Uber *Trip, Transporte", "UBER EATS, Alimentação",
            "Loja Uberlândia, Outras despesas", "99app *corrida, Transporte", "Amazon Prime Video, Assinaturas",
            "Farmácia Popular, Saúde", "Barbearia Lima, Outras despesas", "IFD*Cantina, Alimentação"})
    void expenses(String description, String category) {
        assertThat(name(CategoryType.EXPENSE, description)).isEqualTo(category);
    }

    @Test
    void income() {
        assertThat(name(CategoryType.INCOME, "Pagamento de salário")).isEqualTo("Salário");
        assertThat(name(CategoryType.INCOME, "Juros s/ capital ABCD4")).isEqualTo("Investimentos");
        assertThat(name(CategoryType.INCOME, "Pix recebido - Mercado Livre")).isEqualTo("Outras receitas");
    }

    private String name(CategoryType type, String description) {
        UUID id = suggester.suggest(type, description);
        return categories.stream().filter(c -> c.getId().equals(id)).findFirst().orElseThrow().getName();
    }

    private void add(CategoryType type, String name) {
        Category c = new Category();
        c.setId(UUID.randomUUID());
        c.setType(type);
        c.setName(name);
        categories.add(c);
    }
}

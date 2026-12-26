package com.devfalco.nummia.assistant.ai;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Assuntos de investimento que o assistente explica, cada um no modo normal e no modo fácil (para
 * quem está começando). Regras conferidas em dez/2026; ao mudar imposto ou taxa aqui, mude também as
 * calculadoras do front (src/features/investments/calculators.ts).
 */
enum InvestmentTopic {

    PAPER_OR_BRICK("fundo de papel e de tijolo", "\\btijolo\\b|\\b(fundos?|fiis?)( imobiliarios?)? de papel\\b", """
            **Fundo de tijolo x fundo de papel**

            **Tijolo:** o fundo é dono de imóveis de verdade, como shoppings, galpões e escritórios.
            • Ganha com aluguel e com a venda dos imóveis.
            • Riscos: imóvel vazio, inquilino que não paga e imóvel que perde valor.
            • Costuma sofrer quando os juros sobem e se recuperar quando caem.

            **Papel:** o fundo empresta dinheiro para o setor imobiliário, comprando títulos como os CRIs.
            • Ganha com os juros desses títulos, que seguem o CDI ou a inflação (IPCA).
            • Riscos: quem pegou o empréstimo não pagar, e o provento cair junto com o CDI ou a inflação.
            • Costuma pagar mais quando os juros ou a inflação estão altos.

            Também há os híbridos, que misturam os dois, e os fundos de fundos, que compram cotas de outros FIIs. Nos dois tipos, a cota sobe e desce na bolsa.""", """
            **Fundo de tijolo x fundo de papel, do jeito fácil**

            🧱 **Tijolo** é como ser dono de um pedacinho de um shopping. As lojas pagam aluguel e uma parte cai para você. Se uma loja fecha, entra menos.

            📄 **Papel** é como emprestar dinheiro para alguém construir um prédio. A pessoa devolve com juros e uma parte cai para você. Se ela não paga, você recebe menos.

            Resumindo: no tijolo você recebe **aluguel**; no papel você recebe **juros**. Nos dois, o preço do seu pedacinho muda todo dia, então dá para perder dinheiro se vender na hora errada."""),

    REAL_ESTATE_FUND("fundo imobiliário", "\\bfiis?\\b|\\bfundos? imobiliarios?\\b", """
            **Como funciona um fundo imobiliário (FII)**

            Várias pessoas juntam dinheiro em um fundo, e um gestor investe em imóveis ou em títulos do setor imobiliário. Você compra cotas pela bolsa, como se fossem ações.

            **De onde vem o ganho**
            • **Proventos:** o fundo distribui pelo menos 95% do lucro em caixa de cada semestre. A maioria paga todo mês, mas o valor varia e não é garantido.
            • **Cota:** pode valorizar ou cair até você vender.

            **Imposto**
            • Os proventos são isentos para pessoa física quando o fundo tem 100 cotistas ou mais, é negociado em bolsa ou balcão organizado e você tem menos de 10% das cotas.
            • Na venda com lucro, paga 20% sobre o ganho. A isenção de R$ 20 mil por mês das ações não vale para FII.
            • Títulos como CRI e LCI emitidos a partir de 2027 passam a pagar 5% de imposto, o que pode diminuir um pouco os proventos dos fundos de papel.

            **Riscos:** imóvel vazio, calote, cota em queda. Não tem garantia do FGC.""", """
            **Fundo imobiliário do jeito fácil**

            Imagine 1.000 pessoas fazendo uma vaquinha para comprar um shopping. Cada uma fica com um pedacinho. As lojas pagam aluguel, e o aluguel é dividido entre todo mundo.

            • Cada pedacinho se chama **cota**. Você compra pelo aplicativo da corretora.
            • O dinheiro que cai na conta se chama **provento**. Em geral vem todo mês, mas o valor muda.
            • O preço da cota sobe e desce. Se você vender quando ela caiu, perde dinheiro.

            Não é poupança: pode render mais, mas ninguém garante o valor. Por isso, não é lugar para o dinheiro da emergência."""),

    TREASURY("Tesouro Direto", "\\btesouro\\b|\\btitulos? publicos?\\b", """
            **Como funciona o Tesouro Direto**

            Você empresta dinheiro para o governo federal e recebe de volta com juros. É considerado o investimento de menor risco de calote do país.

            **Os principais títulos**
            • **Tesouro Selic:** acompanha a taxa básica de juros e quase não oscila. Muito usado para reserva de emergência.
            • **Prefixado:** você já sabe a taxa na hora da compra.
            • **IPCA+:** paga a inflação mais uma taxa fixa, então protege o poder de compra. Usado para prazos longos.

            **Atenção:** o Prefixado e o IPCA+ mudam de preço todo dia. Se vender antes do vencimento, pode ganhar mais ou perder. Levando até o fim, recebe a taxa combinada.

            **Custos**
            • Imposto só sobre o rendimento: 22,5% até 180 dias, 20% até 360, 17,5% até 720 e 15% acima disso. Nos primeiros 30 dias também tem IOF.
            • Custódia da B3: 0,20% ao ano. No Tesouro Selic, é cobrada só sobre o que passa de R$ 10 mil.

            Para simular, use a calculadora de Tesouro Direto em Investimentos.""", """
            **Tesouro Direto do jeito fácil**

            É como emprestar dinheiro para o governo. Ele usa e devolve depois com um extra, que são os juros.

            Existem três jeitos principais:
            • **Selic:** rende um pouquinho todo dia e dá para tirar quando precisar. Bom para guardar dinheiro de emergência.
            • **Prefixado:** você já sabe hoje quanto vai receber no fim.
            • **IPCA+:** rende sempre acima da inflação, para o seu dinheiro não perder valor com o tempo.

            O cuidado: nos dois últimos, se você tirar antes da data combinada, pode receber menos do que esperava. E uma parte do que rendeu vai para o imposto. Quanto mais tempo deixar, menor ele fica."""),

    FIXED_INCOME("renda fixa", "\\brenda fixa\\b|\\bcdbs?\\b|\\brdbs?\\b|\\blcis?\\b|\\blcas?\\b|\\bfgc\\b", """
            **Como funciona a renda fixa**

            Você empresta dinheiro para um banco, uma empresa ou o governo, e a regra do rendimento é combinada na hora da compra.

            **Como rende**
            • **Pós-fixado:** segue um índice, como 100% do CDI.
            • **Prefixado:** taxa fechada, como 12% ao ano.
            • **Inflação:** IPCA mais uma taxa.

            **Os mais comuns**
            • **CDB e RDB:** empréstimo para o banco. Imposto de 22,5% a 15% sobre o rendimento, menor quanto mais tempo ficar.
            • **LCI e LCA:** ligados a imóveis e ao agro. As emitidas até 31/12/2026 são isentas; as emitidas a partir de 2027 pagam 5%.
            • **Tesouro Direto:** empréstimo para o governo.
            • **Debêntures, CRI e CRA:** empréstimo para empresas, com risco maior.

            **Segurança:** o FGC cobre CDB, RDB, LCI e LCA até R$ 250 mil por CPF e por instituição, com teto de R$ 1 milhão a cada 4 anos. Debêntures, CRI e CRA não têm essa cobertura.

            **Antes de escolher, veja** o prazo, se dá para resgatar antes e quem está pegando o dinheiro. Renda fixa também tem risco.""", """
            **Renda fixa do jeito fácil**

            É como emprestar dinheiro para um amigo que já combina como vai te pagar. Só que o "amigo" é um banco, uma empresa ou o governo.

            • Emprestou para o banco: chama **CDB**. Se for ligado a imóveis ou ao agro, é **LCI** ou **LCA**.
            • Emprestou para o governo: chama **Tesouro Direto**.

            Quando aparece "100% do CDI", quer dizer que rende perto da taxa de juros do país.

            E se o banco quebrar? Existe um seguro, o **FGC**, que devolve até R$ 250 mil por banco no CDB, na LCI e na LCA.

            O cuidado: olhe **quando** você pode tirar o dinheiro. Alguns só devolvem no fim do prazo."""),

    VARIABLE_INCOME("renda variável", "\\brenda variavel\\b|\\bacoes\\b|\\betfs?\\b|\\bbolsa de valores\\b|\\bacao\\b.*\\b(compr|bolsa)", """
            **Como funciona a renda variável**

            Não existe taxa combinada: o resultado depende do preço, que muda todo dia. Pode render mais que a renda fixa e também pode dar prejuízo.

            **Os mais comuns**
            • **Ações:** um pedaço de uma empresa. Você ganha se ela se valorizar e quando ela distribui lucro (dividendos).
            • **ETFs:** um fundo negociado na bolsa que segue um índice, como o Ibovespa. Com uma compra, você investe em várias empresas.
            • **FIIs:** cotas de fundos imobiliários.

            **Para diminuir o risco:** pense em prazos longos, não concentre em um ativo só e não use o dinheiro da emergência. Não tem garantia do FGC.""", """
            **Renda variável do jeito fácil**

            É como virar sócio de uma padaria. Se ela vende bem, o seu pedaço vale mais e você recebe parte do lucro. Se vende mal, o seu pedaço vale menos.

            • **Ação:** pedacinho de uma empresa.
            • **ETF:** uma cesta com pedacinhos de várias empresas.
            • **FII:** pedacinho de imóveis.

            Na renda fixa você sabe a regra do rendimento. Aqui ninguém sabe quanto vai dar, nem se vai dar. Por isso, use só dinheiro que você pode deixar parado por anos.""");

    private final String title;
    private final Pattern pattern;
    private final String normal;
    private final String easy;

    InvestmentTopic(String title, String regex, String normal, String easy) {
        this.title = title;
        this.pattern = Pattern.compile(regex);
        this.normal = normal;
        this.easy = easy;
    }

    String title() {
        return title;
    }

    String explain(boolean easyMode) {
        return easyMode ? easy : normal;
    }

    /** Assuntos citados no texto já normalizado (sem acentos, minúsculo). */
    static List<InvestmentTopic> in(String q) {
        List<InvestmentTopic> found = Arrays.stream(values()).filter(t -> t.pattern.matcher(q).find()).toList();
        // "fundo imobiliário de papel" é sobre papel e tijolo, não sobre FII em geral.
        return found.contains(PAPER_OR_BRICK) ? found.stream().filter(t -> t != REAL_ESTATE_FUND).toList() : found;
    }
}

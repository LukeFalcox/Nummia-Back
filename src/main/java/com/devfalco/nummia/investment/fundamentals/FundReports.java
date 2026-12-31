package com.devfalco.nummia.investment.fundamentals;

import com.devfalco.nummia.investment.fundamentals.CvmTable.Row;
import com.devfalco.nummia.investment.fundamentals.FundData.AssetKind;
import com.devfalco.nummia.investment.fundamentals.FundData.MonthValue;
import com.devfalco.nummia.investment.fundamentals.FundData.Properties;
import com.devfalco.nummia.investment.fundamentals.FundData.Property;
import com.devfalco.nummia.investment.fundamentals.FundData.Slice;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

/** Monta os dados de cada FII listado a partir dos informes que os fundos entregam à CVM. */
final class FundReports {

    private static final Pattern ISIN = Pattern.compile("^BR([A-Z0-9]{4})CTF");
    /** Fundos que trocaram de código na bolsa e mantêm o ISIN antigo na CVM: antigo -> novo. */
    private static final Map<String, String> RENAMED = Map.of("CVBI", "PCIP", "MALL", "PMLL", "RVBI", "PSEC",
            "VCRR", "STAY");
    /** Sem informe há mais tempo que isso, o fundo provavelmente acabou. */
    private static final int MAX_DELAY_MONTHS = 4;
    /** Patrimônio dividido pelas cotas precisa dar o valor da cota informado. */
    private static final double UNIT_VALUE_TOLERANCE = 0.02;
    /** Vários fundos preenchem outra conta neste campo; nenhum paga mais de 3% em um mês comum. */
    private static final double MAX_MONTHLY_YIELD = 0.03;
    /** Taxa de administração do ano fora dessa faixa: o fundo informou em outra unidade ou só uma parte. */
    private static final double[] YEARLY_FEE = {0.002, 0.03};
    /** O rendimento por cota só vale se as duas contas (o % do mês e o total a distribuir) derem o mesmo. */
    private static final double INCOME_TOLERANCE = 0.02;
    private static final int LARGEST_PROPERTIES = 5;

    private static final String[] PROPERTY_COLUMNS = {"Direitos_Bens_Imoveis", "Acoes_Sociedades_Atividades_FII",
            "Cotas_Sociedades_Atividades_FII", "CEPAC"};
    private static final String[] CREDIT_COLUMNS = {"CRI", "CRI_CRA", "Letras_Hipotecarias", "LCI", "LCI_LCA", "LIG",
            "Debentures"};

    private record General(YearMonth month, int version, String name, String segment, String management,
                           String administrator, LocalDate start, boolean listed, String investors, String term,
                           LocalDate termEnd) {
    }

    private record Month(int version, double netAssets, double units, double unitValue, Double yield, Integer holders,
                         Double fee) {
    }

    private record Building(int version, LocalDate date, String name, double area, Double vacancy, double revenue) {
    }

    private FundReports() {
    }

    /**
     * @param monthly   informes mensais, do ano mais antigo para o mais novo
     * @param quarterly informe trimestral mais novo, ou null
     */
    static Map<String, FundData> parse(List<ZipFile> monthly, ZipFile quarterly) throws IOException {
        Map<String, General> general = new HashMap<>();
        // Fundos copiam o código de outro por engano: vale quem usou primeiro.
        Map<String, Map<String, YearMonth>> firstUse = new HashMap<>();
        for (ZipFile zip : monthly) {
            CvmTable.read(zip, "inf_mensal_fii_geral", row -> {
                YearMonth month = month(row);
                if (month == null) return;
                String cnpj = cnpj(row);
                Matcher isin = ISIN.matcher(row.text("Codigo_ISIN"));
                if (isin.find()) {
                    firstUse.computeIfAbsent(isin.group(1), k -> new HashMap<>())
                            .merge(cnpj, month, (a, b) -> a.isBefore(b) ? a : b);
                }
                General old = general.get(cnpj);
                if (old == null || newer(month, version(row), old.month, old.version)) {
                    general.put(cnpj, new General(month, version(row), row.text("Nome_Fundo_Classe"),
                            row.text("Segmento_Atuacao"), row.text("Tipo_Gestao"), row.text("Nome_Administrador"),
                            row.date("Data_Funcionamento"), row.text("Mercado_Negociacao_Bolsa").startsWith("S"),
                            row.text("Publico_Alvo"), row.text("Prazo_Duracao"), row.date("Data_Prazo_Duracao")));
                }
            });
        }
        YearMonth newest = general.values().stream().map(General::month).max(Comparator.naturalOrder())
                .orElseThrow(() -> new IOException("informe mensal vazio"));

        Map<String, String> owners = new TreeMap<>();
        firstUse.forEach((ticker, uses) -> {
            YearMonth first = uses.values().stream().min(Comparator.naturalOrder()).orElseThrow();
            List<String> oldest = uses.entrySet().stream().filter(e -> e.getValue().equals(first))
                    .map(Map.Entry::getKey).toList();
            // Dois ao mesmo tempo: melhor sem dados que com os dados do fundo errado.
            if (oldest.size() > 1) return;
            General g = general.get(oldest.getFirst());
            if (!g.listed || g.month.isBefore(newest.minusMonths(MAX_DELAY_MONTHS))) return;
            owners.put(ticker, oldest.getFirst());
        });
        RENAMED.forEach((old, current) -> {
            if (owners.containsKey(old)) owners.putIfAbsent(current, owners.get(old));
        });

        Map<String, TreeMap<YearMonth, Month>> months = months(monthly);
        Map<String, List<Slice>> composition = composition(monthly, general);
        Map<String, Double> payable = payable(monthly, general);
        Map<String, Properties> properties = quarterly == null ? Map.of() : properties(quarterly);
        Map<String, FundData> out = new TreeMap<>();
        owners.forEach((ticker, cnpj) -> {
            TreeMap<YearMonth, Month> all = months.get(cnpj);
            if (all == null) return;
            out.put(ticker + "11", fund(cnpj, general.get(cnpj), all, composition.get(cnpj), properties.get(cnpj),
                    payable.get(cnpj)));
        });
        return out;
    }

    private static FundData fund(String cnpj, General g, TreeMap<YearMonth, Month> all, List<Slice> composition,
                                 Properties properties, Double payable) {
        YearMonth last = all.lastKey();
        Month current = all.get(last);
        var year = all.tailMap(last.minusMonths(11));
        List<MonthValue> history = year.entrySet().stream().filter(e -> consistent(e.getValue()))
                .map(e -> new MonthValue(e.getKey().toString(), decimal(e.getValue().unitValue, 2))).toList();
        boolean validYield = year.size() == 12 && year.values().stream()
                .allMatch(m -> m.yield != null && m.yield >= 0 && m.yield <= MAX_MONTHLY_YIELD);
        double yield = validYield ? year.values().stream().mapToDouble(Month::yield).sum() * 100 : 0;
        return new FundData(g.name, blankToNull(g.segment), blankToNull(g.management), blankToNull(g.administrator),
                g.start, last.atEndOfMonth(), positive(current.netAssets, 2), positive(current.units, 0),
                consistent(current) ? decimal(current.unitValue, 2) : null, current.holders,
                yield > 0 ? decimal(yield, 2) : null, history, composition == null ? List.of() : composition, properties,
                cnpj, blankToNull(g.investors), blankToNull(g.term), g.termEnd, yearlyFee(year.values()),
                lastIncome(last, current, all.get(last.minusMonths(1)), payable));
    }

    private static BigDecimal yearlyFee(Collection<Month> year) {
        if (year.size() < 12 || year.stream().anyMatch(m -> m.fee == null || m.fee < 0)) return null;
        double fee = year.stream().mapToDouble(Month::fee).sum();
        return fee < YEARLY_FEE[0] || fee > YEARLY_FEE[1] ? null : decimal(fee * 100, 2);
    }

    /** O % do mês é sobre a cota do mês anterior. */
    private static MonthValue lastIncome(YearMonth month, Month current, Month before, Double payable) {
        if (before == null || !consistent(before) || !consistent(current) || current.yield == null
                || current.yield <= 0 || current.yield > MAX_MONTHLY_YIELD || payable == null) return null;
        double income = current.yield * before.unitValue;
        if (Math.abs(payable / current.units / income - 1) > INCOME_TOLERANCE) return null;
        return new MonthValue(month.toString(), decimal(income, 2));
    }

    private static boolean consistent(Month m) {
        return m.unitValue > 0 && m.units > 0
                && Math.abs(m.netAssets / m.units / m.unitValue - 1) <= UNIT_VALUE_TOLERANCE;
    }

    private static Map<String, TreeMap<YearMonth, Month>> months(List<ZipFile> monthly) throws IOException {
        Map<String, TreeMap<YearMonth, Month>> out = new HashMap<>();
        for (ZipFile zip : monthly) {
            CvmTable.read(zip, "inf_mensal_fii_complemento", row -> {
                YearMonth month = month(row);
                if (month == null) return;
                var fund = out.computeIfAbsent(cnpj(row), k -> new TreeMap<>());
                Month old = fund.get(month);
                if (old != null && old.version > version(row)) return;
                Double holders = row.number("Total_Numero_Cotistas");
                fund.put(month, new Month(version(row), row.numberOrZero("Patrimonio_Liquido"),
                        row.numberOrZero("Cotas_Emitidas"), row.numberOrZero("Valor_Patrimonial_Cotas"),
                        row.number("Percentual_Dividend_Yield_Mes"),
                        holders == null || holders <= 0 ? null : holders.intValue(),
                        row.number("Percentual_Despesas_Taxa_Administracao")));
            });
        }
        return out;
    }

    private static Map<String, List<Slice>> composition(List<ZipFile> monthly, Map<String, General> general)
            throws IOException {
        Map<String, List<Slice>> out = new HashMap<>();
        Map<String, Integer> versions = new HashMap<>();
        for (ZipFile zip : monthly) {
            CvmTable.read(zip, "inf_mensal_fii_ativo_passivo", row -> {
                String cnpj = cnpj(row);
                General g = general.get(cnpj);
                if (g == null || !g.month.equals(month(row)) || versions.getOrDefault(cnpj, 0) > version(row)) return;
                versions.put(cnpj, version(row));
                out.put(cnpj, slices(row));
            });
        }
        return out;
    }

    /** Total de rendimentos a distribuir no último informe. */
    private static Map<String, Double> payable(List<ZipFile> monthly, Map<String, General> general) throws IOException {
        Map<String, Double> out = new HashMap<>();
        Map<String, Integer> versions = new HashMap<>();
        for (ZipFile zip : monthly) {
            CvmTable.read(zip, "inf_mensal_fii_ativo_passivo", row -> {
                String cnpj = cnpj(row);
                General g = general.get(cnpj);
                if (g == null || !g.month.equals(month(row)) || versions.getOrDefault(cnpj, 0) > version(row)) return;
                versions.put(cnpj, version(row));
                out.put(cnpj, row.numberOrZero("Rendimentos_Distribuir"));
            });
        }
        return out;
    }

    private static List<Slice> slices(Row row) {
        double invested = row.numberOrZero("Total_Investido");
        double cash = Math.max(0, row.numberOrZero("Total_Necessidades_Liquidez"));
        double properties = sum(row, PROPERTY_COLUMNS);
        double credit = sum(row, CREDIT_COLUMNS);
        double funds = row.numberOrZero("FII");
        double other = invested - properties - credit - funds;
        double total = invested + cash;
        // As partes não podem somar mais que o todo.
        if (total <= 0 || other < -0.01 * total) return List.of();
        List<Slice> slices = new ArrayList<>();
        add(slices, AssetKind.PROPERTIES, properties / total);
        add(slices, AssetKind.CREDIT, credit / total);
        add(slices, AssetKind.FUNDS, funds / total);
        add(slices, AssetKind.CASH, cash / total);
        add(slices, AssetKind.OTHER, other / total);
        slices.sort(Comparator.comparing(Slice::percent).reversed());
        return slices;
    }

    private static void add(List<Slice> slices, AssetKind kind, double share) {
        BigDecimal percent = decimal(share * 100, 1);
        if (percent.signum() > 0) slices.add(new Slice(kind, percent));
    }

    private static Map<String, Properties> properties(ZipFile quarterly) throws IOException {
        Map<String, List<Building>> all = new HashMap<>();
        CvmTable.read(quarterly, "inf_trimestral_fii_imovel", row -> {
            LocalDate date = row.date("Data_Referencia");
            if (date == null || !row.text("Classe").equals("Imóveis para renda acabados")) return;
            all.computeIfAbsent(cnpj(row), k -> new ArrayList<>()).add(new Building(version(row), date,
                    row.text("Nome_Imovel"), row.numberOrZero("Area"), row.number("Percentual_Vacancia"),
                    row.numberOrZero("Percentual_Receitas_FII")));
        });
        Map<String, Properties> out = new HashMap<>();
        all.forEach((cnpj, rows) -> {
            LocalDate date = rows.stream().map(Building::date).max(Comparator.naturalOrder()).orElseThrow();
            int version = rows.stream().filter(b -> b.date.equals(date)).mapToInt(Building::version).max().orElseThrow();
            List<Building> buildings = rows.stream().filter(b -> b.date.equals(date) && b.version == version).toList();
            out.put(cnpj, new Properties(date, buildings.size(), vacancy(buildings), largest(buildings)));
        });
        return out;
    }

    private static BigDecimal vacancy(List<Building> buildings) {
        double area = 0;
        double empty = 0;
        for (Building b : buildings) {
            if (b.vacancy == null || b.vacancy < 0 || b.vacancy > 1 || b.area <= 0) return null;
            // Imóvel vazio não dá receita: o fundo informou a ocupação no lugar da vacância.
            if (b.vacancy > 0.99 && b.revenue > 0) return null;
            area += b.area;
            empty += b.area * b.vacancy;
        }
        return decimal(empty / area * 100, 1);
    }

    private static List<Property> largest(List<Building> buildings) {
        double total = buildings.stream().mapToDouble(Building::revenue).sum();
        if (total <= 0 || total > 1.05) return List.of();
        return buildings.stream().filter(b -> b.revenue > 0 && b.name.length() > 1)
                .sorted(Comparator.comparingDouble(Building::revenue).reversed()).limit(LARGEST_PROPERTIES)
                .map(b -> new Property(b.name, decimal(b.revenue * 100, 1))).toList();
    }

    private static boolean newer(YearMonth month, int version, YearMonth oldMonth, int oldVersion) {
        return month.isAfter(oldMonth) || month.equals(oldMonth) && version >= oldVersion;
    }

    private static String cnpj(Row row) {
        return row.text("CNPJ_Fundo_Classe");
    }

    private static int version(Row row) {
        return (int) row.numberOrZero("Versao");
    }

    private static YearMonth month(Row row) {
        LocalDate date = row.date("Data_Referencia");
        return date == null ? null : YearMonth.from(date);
    }

    private static double sum(Row row, String[] columns) {
        double total = 0;
        for (String c : columns) total += row.numberOrZero(c);
        return total;
    }

    private static BigDecimal positive(double value, int scale) {
        return value > 0 ? decimal(value, scale) : null;
    }

    private static BigDecimal decimal(double value, int scale) {
        return BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_UP);
    }

    private static String blankToNull(String s) {
        return s.isBlank() ? null : s;
    }
}

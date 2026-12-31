package com.devfalco.nummia.investment.fundamentals;

import com.devfalco.nummia.investment.fundamentals.CvmTable.Row;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

/**
 * Lucro de 12 meses e patrimônio de cada empresa listada, dos balanços da CVM: o último trimestral
 * (ITR) mais o anual (DFP) menos o mesmo período do ano anterior.
 *
 * <p>Parte das empresas informa a quantidade de ações em milhares, sem dizer. Por isso a quantidade só
 * vale se o lucro dividido por ela der o lucro por ação que a própria empresa publicou.
 */
final class CompanyReports {

    private static final Pattern SHARE = Pattern.compile("[A-Z][A-Z0-9]{3}[3-8]");
    private static final Pattern UNIT = Pattern.compile("[A-Z][A-Z0-9]{3}11");
    private static final Pattern UNIT_PART = Pattern.compile("(\\d+)\\s*(?:ON|PN|a[çc]|[A-Z]{4}\\d)");
    private static final Pattern EQUITY = Pattern.compile("2\\.\\d\\d");
    private static final Pattern RESULT = Pattern.compile("3\\.\\d\\d");
    private static final Pattern FINANCING = Pattern.compile("6\\.03\\.\\d\\d");
    private static final Pattern DIVIDENDS = Pattern.compile("dividendo|\\bjcp\\b|juros.*capital proprio");
    private static final Pattern NOT_OWN_DIVIDENDS =
            Pattern.compile("nao control|minoritari|recebid|\\bscps?\\b|\\bspes?\\b|controladas|emprestimo");
    /** O BTG preenche o código da unit com zeros. */
    private static final String BTG = "30.306.294/0001-45";

    private record Listing(String cnpj, int shares) {
    }

    /** Um período de uma demonstração do resultado. */
    private static final class Period {
        final LocalDate start;
        final LocalDate end;
        int version;
        String revenueName = "";
        double revenue;
        double profit;
        double ownersProfit;
        int dividendsVersion;
        /** Dividendos e JCP pagos aos sócios da empresa; null se o fluxo de caixa não separa. */
        Double dividends;
        final Map<String, Double> perShare = new HashMap<>();

        Period(LocalDate start, LocalDate end) {
            this.start = start;
            this.end = end;
        }

        /** Só a parte dos sócios da empresa, ou null se ela não foi separada da dos minoritários. */
        Double owners(boolean hasMinorities) {
            if (ownersProfit != 0) return ownersProfit;
            return hasMinorities ? null : Double.valueOf(profit);
        }
    }

    private static final class Balance {
        int version;
        double equity;
        double minorities;
    }

    /** Um balanço entregue: trimestral ou anual, consolidado ou não. */
    private static final class Report {
        final boolean annual;
        final LocalDate date;
        final Map<String, Period> periods = new HashMap<>();
        final Balance balance = new Balance();
        double shares;

        Report(boolean annual, LocalDate date) {
            this.annual = annual;
            this.date = date;
        }

        /** O acumulado do ano: é o período que começa mais cedo. */
        Period accumulated(boolean previous) {
            return periods.entrySet().stream().filter(e -> e.getKey().startsWith("PEN") == previous)
                    .map(Map.Entry::getValue).min(Comparator.comparing(p -> p.start)).orElse(null);
        }
    }

    private final Map<String, Listing> listings = new TreeMap<>();
    private final Map<String, String[]> companies = new HashMap<>();
    private final Set<String> cnpjs = new HashSet<>();
    private final Map<String, Report> consolidated = new HashMap<>();
    private final Map<String, Report> individual = new HashMap<>();

    private CompanyReports() {
    }

    /**
     * @param registry  formulários cadastrais (FCA), do mais antigo para o mais novo
     * @param quarterly ITR
     * @param annual    DFP
     */
    static Map<String, CompanyData> parse(List<ZipFile> registry, List<ZipFile> quarterly, List<ZipFile> annual)
            throws IOException {
        CompanyReports reports = new CompanyReports();
        for (ZipFile zip : registry) reports.readRegistry(zip);
        for (ZipFile zip : quarterly) reports.readStatements(zip, "itr", false);
        for (ZipFile zip : annual) reports.readStatements(zip, "dfp", true);
        Map<String, CompanyData> out = new TreeMap<>();
        reports.listings.forEach((ticker, listing) -> {
            CompanyData data = reports.company(listing);
            if (data != null) out.put(ticker, data);
        });
        return out;
    }

    private void readRegistry(ZipFile zip) throws IOException {
        Map<String, Listing> found = new HashMap<>();
        Set<String> disputed = new HashSet<>();
        CvmTable.read(zip, "fca_cia_aberta_valor_mobiliario", row -> {
            if (!row.text("Data_Fim_Negociacao").isEmpty() || !row.text("Data_Fim_Listagem").isEmpty()) return;
            String cnpj = row.text("CNPJ_Companhia");
            String ticker = row.text("Codigo_Negociacao");
            boolean unit = row.text("Valor_Mobiliario").equals("Units");
            if (unit && cnpj.equals(BTG)) ticker = "BPAC11";
            int shares = !unit && SHARE.matcher(ticker).matches() ? 1
                    : unit && UNIT.matcher(ticker).matches() ? unitShares(row.text("Composicao_BDR_Unit")) : 0;
            if (shares == 0) return;
            Listing old = found.put(ticker, new Listing(cnpj, shares));
            if (old != null && !old.cnpj.equals(cnpj)) disputed.add(ticker);
        });
        disputed.forEach(found::remove);
        listings.putAll(found);
        listings.values().forEach(l -> cnpjs.add(l.cnpj));
        CvmTable.read(zip, "fca_cia_aberta_geral", row -> companies.put(row.text("CNPJ_Companhia"),
                new String[] {row.text("Nome_Empresarial"), row.text("Setor_Atividade")}));
    }

    /** "1 ON + 2 PN" são 3 ações. Zero se não der para entender. */
    static int unitShares(String composition) {
        if (composition.toLowerCase().contains("recibo")) return 0;
        Matcher m = UNIT_PART.matcher(composition);
        int total = 0;
        while (m.find()) total += Integer.parseInt(m.group(1));
        return total <= 20 ? total : 0;
    }

    private void readStatements(ZipFile zip, String prefix, boolean annual) throws IOException {
        Predicate<String> listed = line -> line.length() > 18 && cnpjs.contains(line.substring(0, 18));
        for (boolean whole : new boolean[] {true, false}) {
            String suffix = whole ? "_con" : "_ind";
            Map<String, Report> reports = whole ? consolidated : individual;
            CvmTable.read(zip, prefix + "_cia_aberta_DRE" + suffix, listed, row -> readResult(reports, row, annual));
            CvmTable.read(zip, prefix + "_cia_aberta_BPP" + suffix, listed, row -> readBalance(reports, row, annual));
            // Fluxo de caixa: cada empresa usa um dos dois métodos.
            for (String method : new String[] {"_cia_aberta_DFC_MD", "_cia_aberta_DFC_MI"}) {
                CvmTable.read(zip, prefix + method + suffix, line -> line.contains(";6.03.") && listed.test(line),
                        row -> readDividends(reports, row, annual));
            }
        }
        CvmTable.read(zip, prefix + "_cia_aberta_composicao_capital", listed, row -> {
            double shares = row.numberOrZero("QT_ACAO_TOTAL_CAP_INTEGR") - row.numberOrZero("QT_ACAO_TOTAL_TESOURO");
            for (Map<String, Report> reports : List.of(consolidated, individual)) {
                Report report = reports.get(key(row, annual));
                if (report != null) report.shares = shares;
            }
        });
    }

    private static void readResult(Map<String, Report> reports, Row row, boolean annual) {
        String account = row.text("CD_CONTA");
        String name = row.text("DS_CONTA");
        boolean perShare = account.startsWith("3.99");
        boolean revenue = account.equals("3.01");
        boolean profit = RESULT.matcher(account).matches() && name.startsWith("Lucro") && name.endsWith("do Período")
                && !name.contains("ontinuad") && !name.contains("ntes");
        boolean owners = account.matches("3\\.\\d\\d\\.01") && name.contains("Empresa Controladora");
        LocalDate start = row.date("DT_INI_EXERC");
        LocalDate end = row.date("DT_FIM_EXERC");
        if (!perShare && !revenue && !profit && !owners || start == null || end == null) return;
        Report report = report(reports, row, annual);
        if (report == null) return;
        Period p = report.periods.computeIfAbsent(row.text("ORDEM_EXERC") + start, k -> new Period(start, end));
        int version = version(row);
        if (version < p.version) return;
        p.version = version;
        double value = row.numberOrZero("VL_CONTA") * scale(row);
        if (perShare) p.perShare.put(account, row.numberOrZero("VL_CONTA"));
        else if (revenue) {
            p.revenue = value;
            p.revenueName = name;
        } else if (profit) p.profit = value;
        else p.ownersProfit = value;
    }

    /** O nome da conta é livre: vale o que fala de dividendo ou JCP pago aos sócios da própria empresa. */
    private static void readDividends(Map<String, Report> reports, Row row, boolean annual) {
        if (!FINANCING.matcher(row.text("CD_CONTA")).matches() || !row.text("MOEDA").equals("REAL")) return;
        String name = Normalizer.normalize(row.text("DS_CONTA"), Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
        if (!DIVIDENDS.matcher(name).find() || NOT_OWN_DIVIDENDS.matcher(name).find()) return;
        Report report = reports.get(key(row, annual));
        Period p = report == null ? null : report.periods.get(row.text("ORDEM_EXERC") + row.date("DT_INI_EXERC"));
        int version = version(row);
        if (p == null || version < p.dividendsVersion) return;
        if (version > p.dividendsVersion) p.dividends = null;
        p.dividendsVersion = version;
        p.dividends = (p.dividends == null ? 0 : p.dividends) - row.numberOrZero("VL_CONTA") * scale(row);
    }

    private static void readBalance(Map<String, Report> reports, Row row, boolean annual) {
        if (row.text("ORDEM_EXERC").startsWith("PEN")) return;
        String account = row.text("CD_CONTA");
        String name = row.text("DS_CONTA");
        boolean equity = EQUITY.matcher(account).matches() && name.startsWith("Patrimônio Líquido");
        boolean minorities = account.matches("2\\.\\d\\d\\.09") && name.contains("Não Controladores");
        if (!equity && !minorities) return;
        Report report = report(reports, row, annual);
        if (report == null || version(row) < report.balance.version) return;
        report.balance.version = version(row);
        double value = row.numberOrZero("VL_CONTA") * scale(row);
        if (equity) report.balance.equity = value;
        else report.balance.minorities = value;
    }

    private static Report report(Map<String, Report> reports, Row row, boolean annual) {
        LocalDate date = row.date("DT_REFER");
        if (date == null || !row.text("MOEDA").equals("REAL")) return null;
        return reports.computeIfAbsent(key(row, annual), k -> new Report(annual, date));
    }

    private static String key(Row row, boolean annual) {
        return row.text("CNPJ_CIA") + (annual ? "|A|" : "|T|") + row.text("DT_REFER");
    }

    private CompanyData company(Listing listing) {
        List<Report> all = reportsOf(consolidated, listing.cnpj);
        if (all.isEmpty()) all = reportsOf(individual, listing.cnpj);
        // No mesmo dia, o anual vale mais que o trimestral.
        Report last = all.stream().filter(r -> r.balance.equity != 0 && r.accumulated(false) != null)
                .max(Comparator.comparing((Report r) -> r.date).thenComparing(r -> r.annual)).orElse(null);
        String[] info = companies.get(listing.cnpj);
        if (last == null || info == null) return null;

        Period current = last.accumulated(false);
        Period year = current;
        Period before = null;
        if (!last.annual) {
            before = last.accumulated(true);
            year = all.stream().filter(r -> r.annual).map(r -> r.accumulated(false))
                    .filter(p -> p != null && p.end.equals(current.start.minusDays(1))).findFirst().orElse(null);
            if (before == null || !before.start.equals(current.start.minusYears(1))
                    || !YearMonth.from(before.end).equals(YearMonth.from(current.end).minusYears(1))) {
                return null;
            }
        }
        if (year == null || !year.start.equals(year.end.plusDays(1).minusYears(1))) return null;

        boolean minorities = last.balance.minorities != 0;
        double equity = last.balance.equity - last.balance.minorities;
        Double income = year.owners(minorities);
        double revenue = year.revenue;
        Double dividends = year.dividends;
        if (before != null) {
            Double now = current.owners(minorities);
            Double then = before.owners(minorities);
            income = income == null || now == null || then == null ? null : Double.valueOf(income + now - then);
            revenue += current.revenue - before.revenue;
            dividends = dividends == null || current.dividends == null || before.dividends == null ? null
                    : Double.valueOf(dividends + current.dividends - before.dividends);
        }
        // Bancos e seguradoras têm outra "receita"; e uma holding lucra mais do que vende.
        boolean sales = year.revenueName.startsWith("Receita de Venda") && revenue > 0;
        Double margin = sales && income != null && Math.abs(income) <= revenue ? income / revenue * 100 : null;

        double shares = shares(last, current, year, minorities, equity);
        boolean known = shares > 0;
        return new CompanyData(info[0], info[1].isBlank() ? null : info[1], last.date, decimal(income, 0),
                sales ? decimal(revenue, 0) : null, decimal(equity, 0),
                income != null && equity > 0 ? decimal(income / equity * 100, 1) : null, decimal(margin, 1),
                known && income != null ? decimal(income / shares * listing.shares, 4) : null,
                known ? decimal(equity / shares * listing.shares, 4) : null, listing.shares,
                known && dividends != null && dividends > 0 ? decimal(dividends / shares * listing.shares, 4) : null);
    }

    /** Quantidade de ações em circulação, conferida; zero se não for confiável. */
    private static double shares(Report last, Period current, Period year, boolean minorities, double equity) {
        if (last.shares <= 0) return 0;
        // ON e PN com direitos muito diferentes: dividir o lucro igualmente daria um número errado.
        var classes = current.perShare.entrySet().stream()
                .filter(e -> e.getKey().matches("3\\.99\\.01\\.\\d\\d") && e.getValue() != 0)
                .mapToDouble(e -> Math.abs(e.getValue())).summaryStatistics();
        if (classes.getCount() > 1 && classes.getMax() / classes.getMin() > 1.15) return 0;
        boolean published = false;
        for (Period p : List.of(current, year)) {
            Double income = p.owners(minorities);
            List<Double> perShare = p.perShare.values().stream().filter(v -> v != 0).toList();
            if (perShare.isEmpty()) continue;
            published = true;
            if (income == null) continue;
            for (int scale : new int[] {1, 1000}) {
                double calculated = income / (last.shares * scale);
                if (perShare.stream().anyMatch(v -> calculated / v > 0.85 && calculated / v < 1.18)) {
                    return last.shares * scale;
                }
            }
        }
        if (published || equity <= 0) return 0;
        // Sem lucro por ação publicado: um patrimônio acima de R$ 500 por ação indica milhares.
        return equity / last.shares > 500 ? last.shares * 1000 : last.shares;
    }

    private static List<Report> reportsOf(Map<String, Report> reports, String cnpj) {
        List<Report> out = new ArrayList<>();
        reports.forEach((key, report) -> {
            if (key.startsWith(cnpj)) out.add(report);
        });
        return out;
    }

    private static int scale(Row row) {
        return row.text("ESCALA_MOEDA").equals("MIL") ? 1000 : 1;
    }

    private static int version(Row row) {
        return (int) row.numberOrZero("VERSAO");
    }

    private static BigDecimal decimal(Double value, int scale) {
        return value == null ? null : BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_UP);
    }
}

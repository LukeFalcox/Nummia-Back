package com.devfalco.nummia.investment.fundamentals;

import com.devfalco.nummia.config.NummiaProperties;
import com.devfalco.nummia.investment.fundamentals.AssetFundamentals.Kind;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;
import java.util.zip.ZipFile;

/** Guarda os dados públicos de FIIs e empresas e devolve os de um código de negociação. */
@Slf4j
@Service
@RequiredArgsConstructor
public class FundamentalsService {

    private static final String FUNDS = "FII/DOC/";
    private static final String COMPANIES = "CIA_ABERTA/DOC/";

    private final CvmClient client;
    private final NummiaProperties properties;
    private final AssetFundamentalsRepository repository;
    private final JsonMapper json;
    private final TransactionTemplate transaction;

    public Optional<FundData> fund(String ticker) {
        return find(ticker, Kind.FUND, FundData.class);
    }

    public Optional<CompanyData> company(String ticker) {
        return find(ticker, Kind.COMPANY, CompanyData.class);
    }

    /** Setor da empresa ou tipo do fundo; um dos dois é sempre null. */
    public record Classification(String sector, FundData.Type fundType) {
    }

    /** Vários códigos em uma consulta só, para a lista da carteira. Quem não está na base fica de fora. */
    public Map<String, Classification> classify(Collection<String> tickers) {
        if (tickers.isEmpty()) return Map.of();
        Map<String, Classification> out = new HashMap<>();
        for (AssetFundamentals f : repository.findByTickerIn(tickers)) {
            out.put(f.getTicker(), f.getKind() == Kind.FUND
                    ? new Classification(null, json.readValue(f.getData(), FundData.class).mainType())
                    : new Classification(json.readValue(f.getData(), CompanyData.class).sector(), null));
        }
        return out;
    }

    /** A primeira busca depois de instalar ainda não terminou. */
    public boolean pending() {
        return properties.fundamentals().enabled()
                && (repository.lastCheck(Kind.FUND) == null || repository.lastCheck(Kind.COMPANY) == null);
    }

    private <T> Optional<T> find(String ticker, Kind kind, Class<T> type) {
        return repository.findByTicker(ticker).filter(f -> f.getKind() == kind)
                .map(f -> json.readValue(f.getData(), type));
    }

    /** Baixa os informes dos FIIs e atualiza a base. Devolve quantos fundos vieram. */
    public int refreshFunds(int year) throws IOException {
        return inFolder(files -> {
            // Três anos: o histórico diz qual fundo usou primeiro cada código.
            List<ZipFile> monthly = files.all(FUNDS + "INF_MENSAL/DADOS/inf_mensal_fii_%d.zip", year - 2, year);
            ZipFile quarterly = files.newest(FUNDS + "INF_TRIMESTRAL/DADOS/inf_trimestral_fii_%d.zip", year);
            return save(Kind.FUND, FundReports.parse(monthly, quarterly), FundData::referenceDate);
        });
    }

    /** Baixa os balanços das empresas e atualiza a base. Devolve quantos códigos vieram. */
    public int refreshCompanies(int year) throws IOException {
        return inFolder(files -> {
            List<ZipFile> registry = files.all(COMPANIES + "FCA/DADOS/fca_cia_aberta_%d.zip", year - 1, year);
            // Só um ano de ITR, que é o arquivo grande: o que já está guardado não se perde.
            ZipFile quarterly = files.newest(COMPANIES + "ITR/DADOS/itr_cia_aberta_%d.zip", year);
            List<ZipFile> annual = files.all(COMPANIES + "DFP/DADOS/dfp_cia_aberta_%d.zip", year - 2, year);
            return save(Kind.COMPANY, CompanyReports.parse(registry, quarterly == null ? List.of() : List.of(quarterly),
                    annual), CompanyData::referenceDate);
        });
    }

    /** Atualiza os códigos que vieram; os outros ficam como estavam, com a data do informe deles. */
    <T> int save(Kind kind, Map<String, T> found, Function<T, LocalDate> date) {
        Instant now = Instant.now();
        transaction.executeWithoutResult(status -> {
            Map<String, AssetFundamentals> known = new HashMap<>();
            repository.findByKind(kind).forEach(f -> known.put(f.getTicker(), f));
            List<AssetFundamentals> changed = new ArrayList<>();
            found.forEach((ticker, data) -> {
                AssetFundamentals f = known.getOrDefault(ticker, new AssetFundamentals());
                if (f.getReferenceDate() == null || !date.apply(data).isBefore(f.getReferenceDate())) {
                    f.setTicker(ticker);
                    f.setKind(kind);
                    f.setReferenceDate(date.apply(data));
                    f.setData(json.writeValueAsString(data));
                }
                f.setCheckedAt(now);
                changed.add(f);
            });
            repository.saveAll(changed);
        });
        return found.size();
    }

    private interface Work {
        int run(Downloads files) throws IOException;
    }

    private int inFolder(Work work) throws IOException {
        Path folder = Files.createTempDirectory("cvm");
        try (Downloads files = new Downloads(folder)) {
            return work.run(files);
        } finally {
            try (Stream<Path> left = Files.list(folder)) {
                for (Path p : left.toList()) Files.deleteIfExists(p);
            }
            Files.deleteIfExists(folder);
        }
    }

    /** Os .zip abertos durante uma atualização. */
    private final class Downloads implements AutoCloseable {
        private final Path folder;
        private final List<ZipFile> open = new ArrayList<>();

        private Downloads(Path folder) {
            this.folder = folder;
        }

        private Optional<ZipFile> open(String path) throws IOException {
            Optional<Path> file = client.download(path, folder);
            if (file.isEmpty()) return Optional.empty();
            ZipFile zip = new ZipFile(file.get().toFile());
            open.add(zip);
            return Optional.of(zip);
        }

        /** Os anos que existirem, do mais antigo para o mais novo. */
        List<ZipFile> all(String path, int from, int to) throws IOException {
            List<ZipFile> out = new ArrayList<>();
            for (int year = from; year <= to; year++) open(path.formatted(year)).ifPresent(out::add);
            if (out.isEmpty()) throw new IOException("a CVM não tem " + path);
            return out;
        }

        /** O arquivo do ano ou, no começo do ano, o do anterior. */
        ZipFile newest(String path, int year) throws IOException {
            Optional<ZipFile> current = open(path.formatted(year));
            return current.isPresent() ? current.get() : open(path.formatted(year - 1)).orElse(null);
        }

        @Override
        public void close() throws IOException {
            for (ZipFile zip : open) zip.close();
        }
    }
}

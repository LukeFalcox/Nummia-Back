package com.devfalco.nummia.investment.fundamentals;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Arquivos no formato da CVM, com fundos e empresas inventados. */
final class CvmZips {

    private final Map<String, StringBuilder> tables = new LinkedHashMap<>();

    CvmZips table(String name, String header) {
        tables.put(name, new StringBuilder(header).append("\r\n"));
        return this;
    }

    CvmZips row(String table, Object... cells) {
        StringBuilder line = new StringBuilder();
        for (Object c : cells) line.append(line.isEmpty() ? "" : ";").append(c);
        tables.get(table).append(line).append("\r\n");
        return this;
    }

    Path write(Path file) throws IOException {
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(file))) {
            for (var e : tables.entrySet()) {
                out.putNextEntry(new ZipEntry(e.getKey() + "_2026.csv"));
                out.write(e.getValue().toString().getBytes(StandardCharsets.ISO_8859_1));
                out.closeEntry();
            }
        }
        return file;
    }

    ZipFile open(Path folder) throws IOException {
        return new ZipFile(write(Files.createTempFile(folder, "cvm", ".zip")).toFile());
    }
}

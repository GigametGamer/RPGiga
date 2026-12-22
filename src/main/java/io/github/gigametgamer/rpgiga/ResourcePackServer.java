package io.github.gigametgamer.rpgiga;

import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Servidor HTTP mínimo: entrega o pack do ModelEngine somado às texturas do RPGiga. */
final class ResourcePackServer {
    static final String PATH = "/rpgiga.zip";

    record Pack(byte[] bytes, byte[] sha1, long modified) {}

    private final Path file;
    private final Path pluginJar;
    private final HttpServer server;
    private final ExecutorService executor;
    private volatile Pack pack;

    /** @param file pack gerado pelo ModelEngine, ou null para usar só as texturas do RPGiga */
    ResourcePackServer(Path file, Path pluginJar, int port) throws IOException {
        this.file = file;
        this.pluginJar = pluginJar;
        server = HttpServer.create(new InetSocketAddress(port), 0);
        executor = Executors.newFixedThreadPool(2, task -> {
            Thread thread = new Thread(task, "RPGiga-ResourcePack");
            thread.setDaemon(true);
            return thread;
        });
        server.setExecutor(executor);
        server.createContext("/", exchange -> {
            try (exchange) {
                Pack current = pack;
                boolean head = exchange.getRequestMethod().equals("HEAD");
                if (!exchange.getRequestURI().getPath().equals(PATH) || current == null) {
                    exchange.sendResponseHeaders(404, -1);
                } else if (!head && !exchange.getRequestMethod().equals("GET")) {
                    exchange.sendResponseHeaders(405, -1);
                } else {
                    exchange.getResponseHeaders().set("Content-Type", "application/zip");
                    exchange.sendResponseHeaders(200, head ? -1 : current.bytes().length);
                    if (!head) exchange.getResponseBody().write(current.bytes());
                }
            }
        });
        server.start();
    }

    /** Relê o arquivo se ele mudou. @return null se o pack ainda não foi gerado. */
    synchronized Pack refresh() throws IOException {
        if (file != null && !Files.isRegularFile(file)) return pack = null;
        long modified = file == null ? 0 : Files.getLastModifiedTime(file).toMillis();
        Pack current = pack;
        if (current != null && current.modified() == modified) return current;
        byte[] bytes = merge();
        try {
            return pack = new Pack(bytes, MessageDigest.getInstance("SHA-1").digest(bytes), modified);
        } catch (NoSuchAlgorithmException ex) {
            throw new IOException(ex);
        }
    }

    private byte[] merge() throws IOException {
        Map<String, byte[]> entries = new TreeMap<>();
        copy(pluginJar, "pack/", entries);
        if (file != null) copy(file, "", entries);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (var entry : entries.entrySet()) {
                ZipEntry target = new ZipEntry(entry.getKey());
                target.setTime(0); // mesmo conteúdo = mesmo hash, e o cliente reaproveita o download
                zip.putNextEntry(target);
                zip.write(entry.getValue());
            }
        }
        return out.toByteArray();
    }

    private static void copy(Path source, String prefix, Map<String, byte[]> entries) throws IOException {
        try (ZipFile zip = new ZipFile(source.toFile())) {
            for (ZipEntry entry : Collections.list(zip.entries())) {
                if (entry.isDirectory() || !entry.getName().startsWith(prefix)) continue;
                try (InputStream in = zip.getInputStream(entry)) {
                    entries.put(entry.getName().substring(prefix.length()), in.readAllBytes());
                }
            }
        }
    }

    void stop() {
        server.stop(0);
        executor.shutdownNow();
    }
}

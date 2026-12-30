package io.fytchj.darksnow.core.pack;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Minimal HTTP server that exposes the generated resource pack.
 */
public final class PackHost implements AutoCloseable {

    private final Logger logger;
    private HttpServer server;
    private ExecutorService executor;
    private int port;

    public PackHost(Logger logger) {
        this.logger = logger;
    }

    /**
     * Starts (or restarts) the server.
     *
     * @return the actual bound port (useful when {@code port} is 0)
     */
    public int start(String host, int port, Path file) throws IOException {
        stop();

        String fileName = file.getFileName().toString();
        HttpServer httpServer = HttpServer.create(new InetSocketAddress(host, port), 0);
        httpServer.createContext("/" + fileName, exchange -> handle(exchange, file));

        ExecutorService pool = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "DarkSnow-PackHost");
            thread.setDaemon(true);
            return thread;
        });
        httpServer.setExecutor(pool);
        httpServer.start();

        this.server = httpServer;
        this.executor = pool;
        this.port = httpServer.getAddress().getPort();
        return this.port;
    }

    public int port() {
        return port;
    }

    private void handle(HttpExchange exchange, Path file) {
        try {
            String method = exchange.getRequestMethod();
            if (!"GET".equalsIgnoreCase(method) && !"HEAD".equalsIgnoreCase(method)) {
                exchange.sendResponseHeaders(405, -1);
                return;
            }
            if (!Files.isRegularFile(file)) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }

            Headers headers = exchange.getResponseHeaders();
            headers.set("Content-Type", "application/zip");
            headers.set("Cache-Control", "no-cache");

            if ("HEAD".equalsIgnoreCase(method)) {
                exchange.sendResponseHeaders(200, -1);
                return;
            }

            long size = Files.size(file);
            exchange.sendResponseHeaders(200, size);
            try (OutputStream output = exchange.getResponseBody()) {
                Files.copy(file, output);
            }
        } catch (IOException exception) {
            logger.log(Level.WARNING, "Resource pack HTTP request failed", exception);
        } finally {
            exchange.close();
        }
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
        port = 0;
    }

    @Override
    public void close() {
        stop();
    }
}
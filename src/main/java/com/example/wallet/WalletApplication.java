package com.example.wallet;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.CountDownLatch;

public class WalletApplication {
    public static void main(String[] args) throws IOException, InterruptedException {
        int port = args.length == 0 ? 3000 : Integer.parseInt(args[0]);
        Path file = args.length < 2 ? Path.of("data", "balances.json") : Path.of(args[1]);
        Path directory = file.toAbsolutePath().getParent();
        Files.createDirectories(directory);
        Path lockFile = directory.resolve(file.getFileName() + ".lock");
        try (var channel = FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                var lock = channel.tryLock()) {
            if (lock == null) {
                throw new IOException("The wallet data is already in use by another server");
            }
            HttpServer server = start(port, new WalletService(file));
            try {
                Runtime.getRuntime().addShutdownHook(new Thread(() -> server.stop(2)));
                System.out.println("Wallet API listening on http://127.0.0.1:" + server.getAddress().getPort());
                new CountDownLatch(1).await();
            } finally {
                server.stop(0);
            }
        }
    }

    static HttpServer start(int port) throws IOException {
        return start(port, new WalletService());
    }

    static HttpServer start(int port, WalletService wallet) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext("/", new WalletController(wallet));
        server.start();
        return server;
    }
}

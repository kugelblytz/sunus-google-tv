package de.kugelblytz.sunustv;

import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

final class PcmServer implements Closeable {
    private final ServerSocket server;
    private final InetAddress lamp;
    private final String path = "/" + UUID.randomUUID() + "/live.wav";
    private final ArrayBlockingQueue<byte[]> queue = new ArrayBlockingQueue<>(4);
    private final Set<Socket> clients = ConcurrentHashMap.newKeySet();
    private volatile Socket player;
    volatile long lastWrite;
    final String url;

    PcmServer(InetAddress lamp) throws IOException {
        this.lamp = Objects.requireNonNull(lamp);
        try (DatagramSocket route = new DatagramSocket()) {
            route.connect(lamp, 1400);
            InetAddress local = route.getLocalAddress();
            if (!(local instanceof Inet4Address) || local.isAnyLocalAddress()) throw new IOException("No route");
            server = new ServerSocket(0, 3, local);
            url = "http://" + local.getHostAddress() + ":" + server.getLocalPort() + path;
        }
        new Thread(this::accept, "Lamp HTTP").start();
    }

    void publish(byte[] pcm, int count) {
        if (player == null) return;
        byte[] frame = Arrays.copyOf(pcm, count);
        if (!queue.offer(frame)) {
            queue.poll();
            queue.offer(frame);
        }
    }

    private void accept() {
        while (!server.isClosed()) {
            try {
                Socket s = server.accept();
                if (!lamp.equals(s.getInetAddress()) || clients.size() >= 3) { s.close(); continue; }
                clients.add(s);
                if (server.isClosed()) { close(); return; }
                new Thread(() -> serve(s), "Lamp WAV").start();
            } catch (IOException e) { close(); }
        }
    }

    static byte[] header() {
        return ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(0x46464952).putInt(-1).putInt(0x45564157).putInt(0x20746d66)
                .putInt(16).putShort((short) 1).putShort((short) 2).putInt(48000).putInt(192000)
                .putShort((short) 4).putShort((short) 16).putInt(0x61746164).putInt(-1).array();
    }

    private void serve(Socket s) {
        try (Socket client = s) {
            client.setSoTimeout(2000);
            client.setTcpNoDelay(true);
            client.setSendBufferSize(16384);
            InputStream in = new BufferedInputStream(client.getInputStream());
            StringBuilder request = new StringBuilder();
            int tail = 0;
            while (tail != 0x0d0a0d0a) {
                int b = in.read();
                if (b < 0 || request.length() >= 8192) return;
                request.append((char)b);
                tail = (tail << 8) | b;
            }
            String[] line = request.substring(0, request.indexOf("\r\n")).split(" ");
            if (line.length != 3 || !path.equals(line[1])) return;
            boolean head = "HEAD".equals(line[0]);
            if (!head && !"GET".equals(line[0])) return;
            OutputStream out = client.getOutputStream();
            out.write(("HTTP/1.1 200 OK\r\nContent-Type: audio/wav\r\nCache-Control: no-cache, no-store\r\n" +
                    "Connection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            if (head) return;
            out.write(header());
            synchronized (this) {
                if (player != null) player.close();
                queue.clear();
                player = s;
            }
            while (player == s && !server.isClosed()) {
                byte[] frame = queue.poll(500, TimeUnit.MILLISECONDS);
                if (frame == null || player != s) continue;
                out.write(frame);
                lastWrite = System.nanoTime();
            }
        } catch (IOException ignored) {
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } finally {
            synchronized (this) { if (player == s) player = null; }
            clients.remove(s);
        }
    }

    @Override public void close() {
        try { server.close(); } catch (IOException ignored) {}
        for (Socket s : clients) try { s.close(); } catch (IOException ignored) {}
        queue.clear();
    }
}

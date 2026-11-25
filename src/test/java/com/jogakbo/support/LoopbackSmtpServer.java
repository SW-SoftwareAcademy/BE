package com.jogakbo.support;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Test-only SMTP receiver. Binds loopback/ephemeral port and never relays mail or logs credentials. */
public final class LoopbackSmtpServer implements AutoCloseable {
    private final ServerSocket listener;
    private final ExecutorService workers = Executors.newCachedThreadPool(runnable -> {
        var worker = new Thread(runnable, "test-loopback-smtp"); worker.setDaemon(true); return worker;
    });
    private final BlockingQueue<String> errors = new LinkedBlockingQueue<>();
    private final BlockingQueue<Received> received = new LinkedBlockingQueue<>();
    private final AtomicInteger response = new AtomicInteger(250);
    private final AtomicInteger submissions = new AtomicInteger();
    private final AtomicInteger authentications = new AtomicInteger();
    private volatile long greetingDelayMs;

    public LoopbackSmtpServer() throws IOException {
        listener = new ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"));
        workers.submit(() -> {
            while (!listener.isClosed()) {
                try { Socket socket = listener.accept(); workers.submit(() -> handle(socket)); }
                catch (IOException error) { if (!listener.isClosed()) throw new UncheckedIOException(error); }
            }
        });
    }

    public int port() { return listener.getLocalPort(); }
    public int submissionCount() { return submissions.get(); }
    public int authenticationCount() { return authentications.get(); }
    public List<String> errors() { return List.copyOf(errors); }
    public void replyWith(int code) { response.set(code); }
    public void delayGreeting(long milliseconds) { greetingDelayMs = milliseconds; }
    public void reset() { received.clear(); errors.clear(); response.set(250); submissions.set(0); authentications.set(0); }
    public Received receive(Duration timeout) throws InterruptedException { return received.poll(timeout.toMillis(), TimeUnit.MILLISECONDS); }

    private void handle(Socket socket) {
        String stage = "GREETING";
        try (socket; var in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
             var out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))) {
            socket.setSoTimeout(15000);
            if (greetingDelayMs > 0) {
                try { Thread.sleep(greetingDelayMs); } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); return; }
            }
            reply(out, "220 localhost test SMTP");
            String from = null;
            List<String> recipients = new ArrayList<>();
            for (String line; (line = in.readLine()) != null;) {
                String command = line.toUpperCase(Locale.ROOT);
                stage = command.split(" ", 2)[0];
                if (command.startsWith("EHLO")) {
                    reply(out, "250-localhost"); reply(out, "250-AUTH PLAIN"); reply(out, "250 8BITMIME");
                } else if (command.startsWith("HELO")) reply(out, "250 localhost");
                else if (command.startsWith("AUTH PLAIN")) {
                    String encoded = line.length() > 11 ? line.substring(11).strip() : "";
                    if (encoded.isEmpty()) { reply(out, "334 "); encoded = in.readLine(); }
                    String decoded = new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
                    String[] credentials = decoded.split("\0", -1);
                    if (credentials.length == 3 && (credentials[0].isEmpty() || credentials[0].equals("smtp-test-user"))
                            && credentials[1].equals("smtp-test-user") && credentials[2].equals("smtp-test-password")) {
                        authentications.incrementAndGet(); reply(out, "235 2.7.0 Authenticated");
                    } else reply(out, "535 5.7.8 Authentication failed");
                } else if (command.startsWith("MAIL FROM:")) { from = line.substring(10); recipients.clear(); reply(out, "250 Sender OK"); }
                else if (command.startsWith("RCPT TO:")) { recipients.add(line.substring(8)); reply(out, "250 Recipient OK"); }
                else if (command.equals("DATA")) {
                    reply(out, "354 End with dot");
                    var data = new StringBuilder();
                    while ((line = in.readLine()) != null && !line.equals(".")) {
                        data.append(line.startsWith("..") ? line.substring(1) : line).append("\r\n");
                    }
                    submissions.incrementAndGet(); int code = response.get();
                    if (code == 250) received.add(new Received(from, List.copyOf(recipients), data.toString().getBytes(StandardCharsets.UTF_8)));
                    reply(out, code + (code == 250 ? " Message accepted" : " Test SMTP rejection"));
                } else if (command.equals("QUIT")) { reply(out, "221 Bye"); return; }
                else if (command.equals("RSET")) { from = null; recipients.clear(); reply(out, "250 Reset"); }
                else if (command.equals("NOOP")) reply(out, "250 OK");
                else reply(out, "502 Unsupported command");
            }
        } catch (IOException error) { errors.add(error.getClass().getSimpleName() + " at " + stage); }
        catch (RuntimeException error) { errors.add(error.getClass().getSimpleName()); }
    }
    private static void reply(BufferedWriter out, String value) throws IOException { out.write(value + "\r\n"); out.flush(); }
    @Override public void close() throws IOException { listener.close(); workers.shutdownNow(); }
    public record Received(String sender, List<String> recipients, byte[] data) {
        public MimeMessage message() throws Exception { return new MimeMessage(Session.getInstance(new Properties()), new ByteArrayInputStream(data)); }
    }
}

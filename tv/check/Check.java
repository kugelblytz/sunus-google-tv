package de.kugelblytz.sunustv;

import com.sun.net.httpserver.HttpServer;
import com.sun.source.util.JavacTask;
import javax.tools.*;
import java.util.concurrent.atomic.*;
import java.util.*;
import java.io.*;
import java.net.*;
import java.nio.*;
import static java.nio.charset.StandardCharsets.*;

public class Check {
    static int checks;
    static void check(boolean ok) {
        if (!ok) throw new AssertionError("Check " + (checks + 1));
        checks++;
    }

    public static void main(String[] args) throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> errors = new DiagnosticCollector<>();
        try (StandardJavaFileManager files = compiler.getStandardFileManager(errors, null, UTF_8)) {
            ((JavacTask) compiler.getTask(null, files, errors, List.of("-source", "17", "-target", "17", "-Xlint:-options"), null,
                    files.getJavaFileObjects(args))).parse();
        }
        if (!errors.getDiagnostics().isEmpty()) throw new AssertionError(errors.getDiagnostics());
        System.out.println("Parsed " + args.length + " Java sources");
        check(!Policy.canStart("lamp", false, true, false));
        check(!Policy.canStart("lamp", true, false, true));
        check(Policy.canStart("lamp", false, false, true));
        check(!Policy.canStart("", true, true, false));
        check(Policy.resume(true, true, true, "saved"));
        check(!Policy.resume(false, true, true, "saved"));
        check(!Policy.resume(true, true, false, "saved"));
        check(!Policy.resume(true, false, true, "saved"));
        check(!Policy.resume(true, true, true, ""));
        check(!Policy.retry(0, true) && !Policy.retry(5, false) && Policy.retry(4, false));
        check(Policy.validCode("012345") && !Policy.validCode("12345A"));
        check(Policy.validPcm("PCM 48000 2 8192") && !Policy.validPcm("ERR failed") && !Policy.validPcm("PCM 44100 2 8192"));
        InetAddress local = InetAddress.getByName("127.0.0.1");
        speaker(local);
        wav(local);
        System.out.println("PASS: " + checks + " checks");
    }

    static void speaker(InetAddress local) throws Exception {
        HttpServer fake = HttpServer.create(new InetSocketAddress(local, 0), 0);
        AtomicReference<String> id = new AtomicReference<>("uuid:RINCON_123");
        AtomicReference<String> uri = new AtomicReference<>("");
        AtomicInteger vol = new AtomicInteger(20), stops = new AtomicInteger(), plays = new AtomicInteger();
        AtomicInteger fault = new AtomicInteger();
        AtomicBoolean validXml = new AtomicBoolean(true);
        fake.createContext("/", e -> {
            String action = e.getRequestHeaders().getFirst("SOAPACTION");
            String body = new String(e.getRequestBody().readAllBytes(), UTF_8);
            String reply = "";
            if (action != null && !body.startsWith("<?xml version=")) validXml.set(false);
            if (action != null && action.contains("#GetVolume") && fault.get() != 0) {
                String error = "<Fault><errorCode>701</errorCode><text>secret</text></Fault>";
                byte[] data = error.getBytes(UTF_8);
                e.sendResponseHeaders(fault.get(), data.length);
                try (OutputStream out = e.getResponseBody()) { out.write(data); }
                return;
            }
            if (action == null && e.getRequestURI().getPath().equals("/xml/device_description.xml"))
                reply = "<UDN>" + id + "</UDN><roomName>TV</roomName><modelName>SYMFONISK</modelName>";
            else if (action == null || !body.contains("<InstanceID>0</InstanceID>")) { e.sendResponseHeaders(400, -1); return; }
            else if (action.contains("#GetVolume")) reply = "<CurrentVolume>" + vol + "</CurrentVolume>";
            else if (action.contains("#SetVolume")) vol.set(Integer.parseInt(body.split("<DesiredVolume>")[1].split("<")[0]));
            else if (action.contains("#SetAVTransportURI")) uri.set(body.split("<CurrentURI>")[1].split("<")[0]);
            else if (action.contains("#GetMediaInfo")) reply = "<CurrentURI>" + uri + "</CurrentURI>";
            else if (action.contains("#Play")) {
                plays.incrementAndGet();
                try { Thread.sleep(2100); } catch (InterruptedException interrupted) { return; }
            } else if (action.contains("#GetTransportInfo")) {
                reply = "<t:CurrentTransportState xmlns:t=\"urn:test\">PLAYING</t:CurrentTransportState>";
            }
            else if (action.contains("#Stop")) stops.incrementAndGet();
            byte[] data = ("\uFEFF<?xml version=\"1.0\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\">" +
                    "<s:Body><u:Response xmlns:u=\"urn:test\">" + reply +
                    "</u:Response></s:Body></s:Envelope>").getBytes(UTF_8);
            e.sendResponseHeaders(200, data.length);
            try (OutputStream out = e.getResponseBody()) { out.write(data); }
        });
        fake.start();
        try {
            Speaker s = Speaker.describe(local, fake.getAddress().getPort());
            check(s.id.equals(id.get()) && s.name.contains("SYMFONISK"));
            String url = "http://127.0.0.1:8123/session/live.wav";
            s.play(url);
            check(plays.get() == 1 && s.owns(url) && vol.get() == 20);
            check(validXml.get());
            check("PLAYING".equals(s.transportState()));
            fault.set(500);
            try { s.volume(); throw new AssertionError(); }
            catch (Speaker.Problem error) {
                check(!error.retry && "GetVolume · HTTP 500 · UPnP 701".equals(error.getMessage()));
                check(!Speaker.explain(error, "x").contains("secret"));
            }
            fault.set(0);
            check(Speaker.explain(new SocketTimeoutException(), "GetVolume").contains("Zeitüberschreitung"));
            check(s.changeVolume(1) == 21 && vol.get() == 21);
            check(s.changeVolume(-1) == 20 && vol.get() == 20);
            vol.set(100); check(s.changeVolume(1) == 100);
            vol.set(0); check(s.changeVolume(-1) == 0);
            s.stopIfOwned(url); check(stops.get() == 1);
            uri.set("other-source");
            s.stopIfOwned(url); check(stops.get() == 1);
            id.set("uuid:RINCON_OTHER");
            try { s.changeVolume(1); throw new AssertionError(); } catch (IOException expected) {}
            try { s.play(url); throw new AssertionError(); } catch (IOException expected) {}
            check(vol.get() == 0 && plays.get() == 1);
        } finally { fake.stop(0); }
    }

    static void wav(InetAddress local) throws Exception {
        try (PcmServer server = new PcmServer(local)) {
            URI uri = URI.create(server.url);
            for (boolean stranger : new boolean[]{true, false}) {
                try (Socket s = new Socket()) {
                    if (stranger) s.bind(new InetSocketAddress("127.0.0.2", 0));
                    s.connect(new InetSocketAddress(local, uri.getPort()));
                    s.setSoTimeout(2000);
                    try {
                        s.getOutputStream().write(("GET " + (stranger ? uri.getPath() : "/wrong") + " HTTP/1.1\r\n\r\n").getBytes(US_ASCII));
                        check(s.getInputStream().read() == -1);
                    } catch (SocketException reset) { check(true); }
                }
            }
            HttpURLConnection head = (HttpURLConnection)uri.toURL().openConnection();
            head.setRequestMethod("HEAD");
            head.setReadTimeout(2000);
            check(head.getResponseCode() == 200 && head.getInputStream().read() == -1);
            head.disconnect();
            URLConnection get = uri.toURL().openConnection();
            get.setReadTimeout(2500);
            try (InputStream in = get.getInputStream()) {
                check(get.getContentType().equals("audio/wav"));
                byte[] h = in.readNBytes(44);
                ByteBuffer b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN);
                check(new String(h, 0, 4, US_ASCII).equals("RIFF") && new String(h, 8, 8, US_ASCII).equals("WAVEfmt "));
                check(b.getInt(24) == 48000 && b.getShort(22) == 2 && b.getShort(34) == 16 && b.getInt(40) == -1);
                byte[] sample = {12, 0, 44, 0};
                for (int i = 0; i < 50 && server.lastWrite == 0; i++) {
                    server.publish(sample, 4);
                    Thread.sleep(10);
                }
                check(Arrays.equals(in.readNBytes(4), sample));
                server.close();
                check(in.readAllBytes().length < 200);
            }
        }
    }
}

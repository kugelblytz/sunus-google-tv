package de.kugelblytz.sunustv;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;

final class Speaker {
    final InetAddress ip;
    final String id, name;
    private final int port;
    private static final String AV = "AVTransport", VOLUME = "RenderingControl";
    private static final String MASTER = "<Channel>Master</Channel>";

    private Speaker(InetAddress ip, int port, String id, String name) {
        this.ip = ip;
        this.port = port;
        this.id = id;
        this.name = name;
    }

    static List<Speaker> discover() throws IOException {
        byte[] search = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n" +
                "MAN: \"ssdp:discover\"\r\nMX: 1\r\nST: urn:schemas-upnp-org:device:ZonePlayer:1\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII);
        Set<InetAddress> peers = new LinkedHashSet<>();
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(250);
            DatagramPacket query = new DatagramPacket(search, search.length, InetAddress.getByName("239.255.255.250"), 1900);
            for (int attempt = 0; attempt < 2; attempt++) {
                socket.send(query);
                long end = System.nanoTime() + 1_200_000_000L;
                while (System.nanoTime() < end && peers.size() < 12 && !Thread.currentThread().isInterrupted()) {
                    DatagramPacket reply = new DatagramPacket(new byte[4096], 4096);
                    try { socket.receive(reply); } catch (SocketTimeoutException ignored) { continue; }
                    String response = new String(reply.getData(), 0, reply.getLength(), StandardCharsets.US_ASCII);
                    if (reply.getAddress().isSiteLocalAddress() && response.contains("ZonePlayer:1"))
                        peers.add(reply.getAddress()); // Never trust a LOCATION URL supplied by the network.
                }
            }
        }
        List<Speaker> speakers = new ArrayList<>();
        for (InetAddress peer : peers) {
            if (Thread.currentThread().isInterrupted()) break;
            try { speakers.add(describe(peer, 1400)); } catch (IOException ignored) {}
        }
        return speakers;
    }

    static Speaker resolve(String saved, String id) throws IOException {
        if (id.isEmpty()) throw new Problem("Keine Lampe ausgewählt", false);
        IOException issue = new Problem("Gespeicherte Lampe nicht gefunden", true);
        if (saved.matches("[0-9.]{7,15}")) {
            try {
                InetAddress ip = InetAddress.getByName(saved);
                if (ip.isSiteLocalAddress()) {
                    Speaker candidate = describe(ip, 1400);
                    if (candidate.id.equals(id)) return candidate;
                    issue = new Problem("Andere Gerätekennung · Lampe neu wählen", false);
                }
            } catch (IOException e) { issue = e; }
        }
        for (Speaker s : discover()) if (s.id.equals(id)) return s;
        throw issue;
    }

    static Speaker describe(InetAddress ip, int port) throws IOException {
        Document xml = new Speaker(ip, port, "", "").request("", "", "");
        String id = field(xml, "UDN");
        if (!id.matches("uuid:RINCON_[A-Za-z0-9_-]+")) throw new IOException("Invalid UDN");
        String room;
        try { room = field(xml, "roomName"); }
        catch (IOException missing) { room = field(xml, "friendlyName"); }
        return new Speaker(ip, port, id, room + " · " + field(xml, "modelName"));
    }

    void verify() throws IOException {
        if (!id.equals(describe(ip, port).id)) throw new Problem("Andere Gerätekennung · Lampe neu wählen", false);
    }

    int volume() throws IOException {
        String value = field(request(VOLUME, "GetVolume", MASTER), "CurrentVolume");
        if (!value.matches("[0-9]{1,3}") || Integer.parseInt(value) > 100) throw new Problem("GetVolume · Wert ungültig", false);
        return Integer.parseInt(value);
    }

    int changeVolume(int delta) throws IOException {
        verify();
        int old = volume();
        int next = Math.max(0, Math.min(100, old + Integer.signum(delta)));
        if (old != next) request(VOLUME, "SetVolume", MASTER + "<DesiredVolume>" + next + "</DesiredVolume>");
        return next;
    }

    void play(String url) throws IOException {
        verify();
        request(AV, "SetAVTransportURI", "<CurrentURI>" + url + "</CurrentURI><CurrentURIMetaData></CurrentURIMetaData>");
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
        try {
            request(AV, "Play", "<Speed>1</Speed>");
        } catch (Problem e) {
            // Some devices acknowledge Play only when buffering is complete.
            if (!(e.getCause() instanceof SocketTimeoutException) || !owns(url)) throw e;
            String state = transportState();
            if (!"PLAYING".equals(state) && !"TRANSITIONING".equals(state)) throw e;
        }
    }

    boolean owns(String url) throws IOException {
        return url.equals(field(request(AV, "GetMediaInfo", ""), "CurrentURI"));
    }

    String transportState() throws IOException {
        return field(request(AV, "GetTransportInfo", ""), "CurrentTransportState");
    }

    static final class Problem extends IOException {
        final boolean retry;
        Problem(String description, boolean retry) { this(description, retry, null); }
        Problem(String description, boolean retry, Throwable cause) {
            super(description, cause);
            this.retry = retry;
        }
    }

    // Only controlled labels and numeric status codes reach the TV. No raw network messages.
    static String explain(Exception e, String step) {
        if (e instanceof Problem) return e.getMessage();
        if (e instanceof SocketTimeoutException) return step + " · Zeitüberschreitung";
        if (e instanceof ConnectException) return step + " · Verbindung abgelehnt";
        if (e instanceof NoRouteToHostException) return step + " · Kein Netzwerkweg";
        if (e instanceof SecurityException) return step + " · Zugriff verweigert";
        if (e instanceof SocketException) return step + " · Netzwerkfehler";
        return step + " · Antwort nicht lesbar";
    }

    private static Problem rejected(String step, int status, InputStream error) {
        String code = "";
        if (error != null) {
            try (InputStream in = error) {
                String text = read(in, 16384);
                java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                        "<(?:[A-Za-z0-9_]+:)?errorCode>[ ]*([0-9]{1,6})[ ]*</").matcher(text);
                if (m.find()) code = " · UPnP " + m.group(1);
            } catch (IOException ignored) {}
        }
        return new Problem(step + " · HTTP " + status + code, code.isEmpty() && status >= 500);
    }

    private static String read(InputStream in, int limit) throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        byte[] b = new byte[4096];
        for (int n; (n = in.read(b)) != -1;) {
            if (data.size() + n > limit) throw new IOException("Response too large");
            data.write(b, 0, n);
        }
        return data.toString("UTF-8");
    }

    void stopIfOwned(String url) throws IOException {
        verify();
        if (owns(url)) request(AV, "Stop", "");
    }

    private Document request(String service, String action, String args) throws IOException {
        String path = service.isEmpty() ? "/xml/device_description.xml" : "/MediaRenderer/" + service + "/Control";
        HttpURLConnection c = (HttpURLConnection) new URL("http", ip.getHostAddress(), port, path).openConnection(Proxy.NO_PROXY);
        c.setInstanceFollowRedirects(false);
        String step = service.isEmpty() ? "Geräteinfo" : action;
        c.setConnectTimeout(4000);
        c.setReadTimeout("Play".equals(action) ? 20000 : 8000);
        c.setRequestProperty("Connection", "close");
        try {
            if (!service.isEmpty()) {
                String urn = "urn:schemas-upnp-org:service:" + service + ":1";
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("SOAPACTION", "\"" + urn + "#" + action + "\"");
                c.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"");
                byte[] body = ("<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
                        "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" " +
                        "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:" + action +
                        " xmlns:u=\"" + urn + "\"><InstanceID>0</InstanceID>" + args + "</u:" + action +
                        "></s:Body></s:Envelope>").getBytes(StandardCharsets.UTF_8);
                // Buffer the small SOAP request, matching the original Sunus client.
                try (OutputStream out = c.getOutputStream()) { out.write(body); }
            }
            int status = c.getResponseCode();
            if (status < 200 || status >= 300) throw rejected(step, status, c.getErrorStream());
            try (InputStream in = c.getInputStream()) {
                String xml = read(in, 262144);
                if (xml.startsWith("\uFEFF")) xml = xml.substring(1);
                xml = xml.trim();
                if (xml.contains("<!DOCTYPE") || xml.indexOf(0) >= 0) throw new Problem(step + " · Ungültiges XML", false);
                if (xml.isEmpty() && Set.of("Play", "Stop", "SetVolume", "SetAVTransportURI").contains(action))
                    return null;
                DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
                factory.setNamespaceAware(true);
                factory.setExpandEntityReferences(false);
                return factory.newDocumentBuilder().parse(new org.xml.sax.InputSource(new StringReader(xml)));
            }
        } catch (Problem p) {
            throw p;
        } catch (Exception e) {
            throw new Problem(explain(e, step), e instanceof IOException, e);
        } finally { c.disconnect(); }
    }

    private static String field(Document xml, String name) throws IOException {
        Node node = xml.getElementsByTagName(name).item(0);
        if (node == null) node = xml.getElementsByTagNameNS("*", name).item(0);
        if (node == null) throw new Problem("Sonos-Antwort · " + name + " fehlt", false);
        return node.getTextContent().trim();
    }
}

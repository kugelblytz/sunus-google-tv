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
        if (id.isEmpty()) throw new IOException();
        if (saved.matches("[0-9.]{7,15}")) {
            try {
                InetAddress ip = InetAddress.getByName(saved);
                if (ip.isSiteLocalAddress()) {
                    Speaker candidate = describe(ip, 1400);
                    if (candidate.id.equals(id)) return candidate;
                }
            } catch (IOException ignored) {}
        }
        for (Speaker s : discover()) if (s.id.equals(id)) return s;
        throw new IOException("Lamp not found");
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
        if (!id.equals(describe(ip, port).id)) throw new IOException("Speaker changed");
    }

    int volume() throws IOException {
        String value = field(request(VOLUME, "GetVolume", MASTER), "CurrentVolume");
        if (!value.matches("[0-9]{1,3}") || Integer.parseInt(value) > 100) throw new IOException();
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
        request(AV, "SetAVTransportURI", "<CurrentURI>" + url + "</CurrentURI><CurrentURIMetaData/>");
        request(AV, "Play", "<Speed>1</Speed>");
    }

    boolean owns(String url) throws IOException {
        return url.equals(field(request(AV, "GetMediaInfo", ""), "CurrentURI"));
    }

    boolean stopped() throws IOException {
        return "STOPPED".equals(field(request(AV, "GetTransportInfo", ""), "CurrentTransportState"));
    }

    void stopIfOwned(String url) throws IOException {
        verify();
        if (owns(url)) request(AV, "Stop", "");
    }

    private Document request(String service, String action, String args) throws IOException {
        String path = service.isEmpty() ? "/xml/device_description.xml" : "/MediaRenderer/" + service + "/Control";
        HttpURLConnection c = (HttpURLConnection) new URL("http", ip.getHostAddress(), port, path).openConnection(Proxy.NO_PROXY);
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(1400);
        c.setReadTimeout(1800);
        try {
            if (!service.isEmpty()) {
                String urn = "urn:schemas-upnp-org:service:" + service + ":1";
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("SOAPACTION", "\"" + urn + "#" + action + "\"");
                c.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"");
                byte[] body = ("<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" " +
                        "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:" + action +
                        " xmlns:u=\"" + urn + "\"><InstanceID>0</InstanceID>" + args + "</u:" + action +
                        "></s:Body></s:Envelope>").getBytes(StandardCharsets.UTF_8);
                c.setFixedLengthStreamingMode(body.length);
                try (OutputStream out = c.getOutputStream()) { out.write(body); }
            }
            if (c.getResponseCode() != 200) throw new IOException("Sonos request failed");
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream data = new ByteArrayOutputStream();
                byte[] b = new byte[4096];
                for (int n; (n = in.read(b)) != -1;) {
                    if (data.size() + n > 262144) throw new IOException("Response too large");
                    data.write(b, 0, n);
                }
                String xml = data.toString("UTF-8");
                if (xml.contains("<!DOCTYPE") || xml.indexOf(0) >= 0) throw new IOException("Unsafe XML");
                DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
                factory.setNamespaceAware(true);
                factory.setExpandEntityReferences(false);
                return factory.newDocumentBuilder().parse(new org.xml.sax.InputSource(new StringReader(xml)));
            }
        } catch (Exception e) {
            throw new IOException("Invalid Sonos response", e);
        } finally { c.disconnect(); }
    }

    private static String field(Document xml, String name) throws IOException {
        Node node = xml.getElementsByTagNameNS("*", name).item(0);
        if (node == null) throw new IOException("Missing " + name);
        return node.getTextContent().trim();
    }
}

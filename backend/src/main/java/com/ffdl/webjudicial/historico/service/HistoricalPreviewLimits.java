package com.ffdl.webjudicial.historico.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.HashSet;
import java.util.Locale;
import java.util.zip.ZipInputStream;
import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

final class HistoricalPreviewLimits {
    private static final int MIB = 1024 * 1024;
    private static final int ENTRY_BYTES = 16 * MIB;
    private static final int TOTAL_BYTES = 64 * MIB;
    private static final int MAX_ENTRIES = 2048;
    private static final int MAX_CELLS = 250_000;
    private static final String SHEETS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";

    private HistoricalPreviewLimits() {}

    static void check(byte[] bytes) throws IOException, SAXException, ParserConfigurationException {
        if (bytes.length > HistoricalWorkbookReader.MAX_BYTES) throw new ResourceLimit();
        if (bytes.length < 4 || bytes[0] != 'P' || bytes[1] != 'K' || bytes[2] != 3 || bytes[3] != 4)
            throw new IOException("Formato ZIP inválido");
        var factory = SAXParserFactory.newDefaultInstance();
        factory.setNamespaceAware(true);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var parser = factory.newSAXParser();
        var cells = new DefaultHandler() {
            private int count;
            @Override public void startElement(String uri, String localName, String name, Attributes attrs)
                    throws SAXException {
                if (SHEETS.equals(uri) && "c".equals(localName) && ++count > MAX_CELLS)
                    throw new SAXException(new ResourceLimit());
            }
        };
        var names = new HashSet<String>();
        int total = 0;
        try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName().toLowerCase(Locale.ROOT);
                if (name.startsWith("/") || name.contains("\\") || name.indexOf(':') >= 0
                        || java.util.Arrays.stream(name.split("/")).anyMatch(p -> p.equals("..") || p.equals("."))
                        || !names.add(name)) throw new IOException("Parte ZIP inválida");
                if (names.size() > MAX_ENTRIES) throw new ResourceLimit();
                int remaining = Math.min(ENTRY_BYTES, TOTAL_BYTES - total);
                byte[] data = zip.readNBytes(remaining + 1);
                if (data.length > remaining) throw new ResourceLimit();
                total += data.length;
                if (name.endsWith(".xml") || name.endsWith(".rels")) {
                    try { parser.parse(new ByteArrayInputStream(data), cells); }
                    catch (SAXException ex) {
                        if (ex.getCause() instanceof ResourceLimit limit) throw limit;
                        throw ex;
                    }
                }
            }
        }
        if (!names.contains("[content_types].xml") || !names.contains("_rels/.rels"))
            throw new IOException("El ZIP carece de un paquete Office");
    }

    static final class ResourceLimit extends RuntimeException {}
}

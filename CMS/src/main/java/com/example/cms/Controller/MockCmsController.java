package com.example.cms.Controller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Document;
import org.xml.sax.InputSource;
import java.io.StringReader;

@RestController
// Allow your frontend to talk to this backend if they run on different configurations
public class MockCmsController {

    private static final Path CONTRACTS_PATH = Path.of("./data/cms-contracts.json");
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final List<Map<String, String>> contractDatabase = new CopyOnWriteArrayList<>();
    private boolean isSystemOnline = true;

    @PostConstruct
    public void loadContracts() {
        try {
            Files.createDirectories(CONTRACTS_PATH.getParent());
            if (Files.exists(CONTRACTS_PATH)) {
                List<Map<String, String>> loaded = objectMapper.readValue(
                        CONTRACTS_PATH.toFile(),
                        new TypeReference<List<Map<String, String>>>() {}
                );
                contractDatabase.clear();
                contractDatabase.addAll(loaded);
            }
        } catch (IOException e) {
            System.err.println("[CMS] Failed to load persisted contracts: " + e.getMessage());
        }
    }

    // 1. SOAP ENDPOINT (Called by your CMS Adapter)
    @PostMapping(
            value = "/mock-cms/services/OrderService",
            consumes = MediaType.TEXT_XML_VALUE,
            produces = MediaType.TEXT_XML_VALUE
    )
    public ResponseEntity<String> handleSoapOrderRequest(@RequestBody String requestXml) {
        if (!isSystemOnline) {
            return ResponseEntity.status(503).body("<soapenv:Fault><faultstring>Legacy CMS Mainframe Offline</faultstring></soapenv:Fault>");
        }

        // Extract values using simple string slicing
        String orderId = extractTagValue(requestXml, "ord:OrderId");
        String clientId = extractTagValue(requestXml, "ord:ClientId");
        String address = extractTagValue(requestXml, "ord:Address");

        Map<String, String> record = new ConcurrentHashMap<>();
        record.put("orderId", orderId);
        record.put("clientId", clientId);
        record.put("address", address);
        record.put("status", "ACTIVE");
        record.put("timestamp", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        contractDatabase.add(0, record);
        persistContracts();

        String soapResponseXml =
                "<soapenv:Envelope xmlns:soapenv=\"http://schemas.xmlsoap.org/soap/envelope/\" xmlns:ord=\"http://example.com/order\">\n" +
                        "   <soapenv:Header/>\n" +
                        "   <soapenv:Body>\n" +
                        "      <ord:OrderResponse>\n" +
                        "         <ord:Status>SUCCESS</ord:Status>\n" +
                        "         <ord:Message>Contract registered and ledger billed successfully.</ord:Message>\n" +
                        "         <ord:ProcessedOrderId>" + escapeXml(orderId) + "</ord:ProcessedOrderId>\n" +
                        "      </ord:OrderResponse>\n" +
                        "   </soapenv:Body>\n" +
                        "</soapenv:Envelope>";

        return ResponseEntity.ok(soapResponseXml);
    }

    // 2. FRONTEND REST ENDPOINTS (To populate your dashboard UI)
    @GetMapping("/api/mock-cms/contracts")
    public List<Map<String, String>> getContracts() {
        return contractDatabase;
    }

    @GetMapping("/api/mock-cms/status")
    public Map<String, Object> getStatus() {
        return Map.of("online", isSystemOnline, "totalRecords", contractDatabase.size());
    }

    @PostMapping("/api/mock-cms/toggle")
    public Map<String, Boolean> toggleStatus() {
        this.isSystemOnline = !this.isSystemOnline;
        return Map.of("online", isSystemOnline);
    }

    @PostMapping("/api/mock-cms/compensate/{orderId}")
    public ResponseEntity<Map<String, Object>> compensateOrder(@PathVariable String orderId) {
        for (int i = 0; i < contractDatabase.size(); i++) {
            Map<String, String> contract = contractDatabase.get(i);
            if (orderId.equals(contract.get("orderId"))) {
                contract.put("status", "CANCELLED (COMPENSATED)");
                contract.put("compensatedAt", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
                persistContracts();
                return ResponseEntity.ok(Map.of(
                        "orderId", orderId,
                        "status", "CANCELLED (COMPENSATED)",
                        "message", "CMS contract compensation applied successfully."
                ));
            }
        }

        return ResponseEntity.ok(Map.of(
                "orderId", orderId,
                "status", "NOT_FOUND",
                "message", "No CMS contract found for compensation."
        ));
    }

    private synchronized void persistContracts() {
        Path temp = null;
        try {
            Files.createDirectories(CONTRACTS_PATH.getParent());
            temp = Files.createTempFile(CONTRACTS_PATH.getParent(), CONTRACTS_PATH.getFileName().toString(), ".tmp");
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(temp.toFile(), contractDatabase);
            Files.move(temp, CONTRACTS_PATH, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            temp = null;
        } catch (IOException e) {
            System.err.println("[CMS] Failed to persist contracts: " + e.getMessage());
        } finally {
            if (temp != null) {
                try { Files.deleteIfExists(temp); } catch (IOException ignored) { }
            }
        }
    }

    private String extractTagValue(String xml, String tagName) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", "");
            factory.setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema", "");
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            factory.setNamespaceAware(true);

            DocumentBuilder builder = factory.newDocumentBuilder();
            Document document = builder.parse(new InputSource(new StringReader(xml)));
            String localName = tagName.substring(tagName.indexOf(':') + 1);
            org.w3c.dom.NodeList nodes = document.getElementsByTagNameNS("*", localName);
            return nodes.getLength() > 0 ? nodes.item(0).getTextContent().trim() : "UNKNOWN";
        } catch (Exception e) {
            return "UNKNOWN";
        }
    }

    private static String escapeXml(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}
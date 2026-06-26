package ie.bitstep.artifuse.model;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.StringWriter;

@Component
public class MavenMetadataWriter {

    private static final Logger log = LoggerFactory.getLogger(MavenMetadataWriter.class);

    public String write(MavenMetadata metadata) {
        log.debug("Serializing maven-metadata.xml for {}:{}", metadata.groupId(), metadata.artifactId());
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            DocumentBuilder builder = factory.newDocumentBuilder();
            Document doc = builder.newDocument();

            Element root = doc.createElement("metadata");
            doc.appendChild(root);

            appendTextElement(doc, root, "groupId", metadata.groupId());
            appendTextElement(doc, root, "artifactId", metadata.artifactId());

            Element versioning = doc.createElement("versioning");
            root.appendChild(versioning);

            if (metadata.latest() != null && !metadata.latest().isBlank()) {
                appendTextElement(doc, versioning, "latest", metadata.latest());
            }
            if (metadata.release() != null && !metadata.release().isBlank()) {
                appendTextElement(doc, versioning, "release", metadata.release());
            }

            if (metadata.versions() != null && !metadata.versions().isEmpty()) {
                Element versions = doc.createElement("versions");
                versioning.appendChild(versions);
                for (String version : metadata.versions()) {
                    appendTextElement(doc, versions, "version", version);
                }
            }

            if (metadata.lastUpdated() != null && !metadata.lastUpdated().isBlank()) {
                appendTextElement(doc, versioning, "lastUpdated", metadata.lastUpdated());
            }

            TransformerFactory transformerFactory = TransformerFactory.newInstance();
            Transformer transformer = transformerFactory.newTransformer();
            transformer.setOutputProperty(OutputKeys.INDENT, "yes");
            transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
            transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2");
            transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no");

            StringWriter writer = new StringWriter();
            transformer.transform(new DOMSource(doc), new StreamResult(writer));
            String xml = writer.toString();
            log.debug("Serialized maven-metadata.xml: {} bytes", xml.length());
            return xml;
        } catch (ParserConfigurationException | TransformerException e) {
            throw new RuntimeException("Failed to serialize MavenMetadata", e);
        }
    }

    private void appendTextElement(Document doc, Element parent, String tagName, String textContent) {
        Element element = doc.createElement(tagName);
        element.setTextContent(textContent);
        parent.appendChild(element);
    }
}

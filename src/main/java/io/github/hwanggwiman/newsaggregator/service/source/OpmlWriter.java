package io.github.hwanggwiman.newsaggregator.service.source;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

/**
 * 소스 목록을 OPML 2.0으로 쓴다. HTTP와 DB를 모르는 순수한 단계다 (OpmlService가 부른다).
 *
 * <p>라벨은 폴더로 나타낸다: 라벨이 여럿인 소스는 각 폴더에 한 번씩, 라벨이 없는 소스는 맨 위 단계에.
 * 다른 리더들이 가장 잘 읽는 모양이고, 우리 가져오기(OpmlReader)는 같은 주소를 합치며 라벨을 합치므로 그대로 돌아온다.
 * 폴더는 라벨 이름순, 폴더 안은 소스 이름순(같으면 주소순). Java에서 정렬한다(DB 정렬 규칙에 맡기지 않음).
 *
 * <p>쓰기는 JDK XMLStreamWriter: 이스케이프(&amp;, &lt;, 따옴표)를 직접 하지 않는다. 기본 구현을 명시해
 * 클래스패스에 다른 StAX 구현이 들어와도 결과가 바뀌지 않게 한다.
 */
final class OpmlWriter {

    /** 내보낼 소스 하나. 엔티티를 받지 않아 테스트에서 DB 없이 만들 수 있다. */
    record Entry(String name, String url, Set<String> labels) {
    }

    private static final Comparator<Entry> BY_NAME = Comparator.comparing(Entry::name).thenComparing(Entry::url);

    private OpmlWriter() {
    }

    static byte[] write(List<Entry> entries, Instant createdAt) {
        Map<String, List<Entry>> byLabel = new TreeMap<>();
        List<Entry> unlabeled = new ArrayList<>();
        for (Entry entry : entries) {
            if (entry.labels().isEmpty()) {
                unlabeled.add(entry);
            }
            for (String label : entry.labels()) {
                byLabel.computeIfAbsent(label, key -> new ArrayList<>()).add(entry);
            }
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            XMLStreamWriter xml = XMLOutputFactory.newDefaultFactory()
                    .createXMLStreamWriter(out, StandardCharsets.UTF_8.name());
            xml.writeStartDocument(StandardCharsets.UTF_8.name(), "1.0");
            newLine(xml, 0);
            xml.writeStartElement("opml");
            xml.writeAttribute("version", "2.0");

            newLine(xml, 1);
            xml.writeStartElement("head");
            newLine(xml, 2);
            xml.writeStartElement("title");
            xml.writeCharacters("News-Aggregator 소스");
            xml.writeEndElement();
            newLine(xml, 2);
            xml.writeStartElement("dateCreated");
            // OPML 2.0은 RFC 822 날짜
            xml.writeCharacters(DateTimeFormatter.RFC_1123_DATE_TIME.format(createdAt.atOffset(ZoneOffset.UTC)));
            xml.writeEndElement();
            newLine(xml, 1);
            xml.writeEndElement();

            newLine(xml, 1);
            xml.writeStartElement("body");
            for (Map.Entry<String, List<Entry>> folder : byLabel.entrySet()) {
                newLine(xml, 2);
                xml.writeStartElement("outline");
                xml.writeAttribute("text", folder.getKey());
                xml.writeAttribute("title", folder.getKey());
                for (Entry entry : folder.getValue().stream().sorted(BY_NAME).toList()) {
                    writeFeed(xml, entry, 3);
                }
                newLine(xml, 2);
                xml.writeEndElement();
            }
            for (Entry entry : unlabeled.stream().sorted(BY_NAME).toList()) {
                writeFeed(xml, entry, 2);
            }
            newLine(xml, 1);
            xml.writeEndElement();

            newLine(xml, 0);
            xml.writeEndElement();
            newLine(xml, 0);
            xml.writeEndDocument();
            xml.close();
        } catch (XMLStreamException e) {
            // 메모리에 쓰므로 입출력 실패는 없다. 생기면 코드 문제라 그대로 알린다
            throw new IllegalStateException("OPML을 쓸 수 없음", e);
        }
        return out.toByteArray();
    }

    private static void writeFeed(XMLStreamWriter xml, Entry entry, int depth) throws XMLStreamException {
        newLine(xml, depth);
        xml.writeEmptyElement("outline");
        xml.writeAttribute("type", "rss");
        xml.writeAttribute("text", entry.name());
        xml.writeAttribute("title", entry.name());
        xml.writeAttribute("xmlUrl", entry.url());
    }

    /** 사람이 열어 볼 수도 있는 파일이라 들여 쓴다. */
    private static void newLine(XMLStreamWriter xml, int depth) throws XMLStreamException {
        xml.writeCharacters("\n" + "  ".repeat(depth));
    }
}

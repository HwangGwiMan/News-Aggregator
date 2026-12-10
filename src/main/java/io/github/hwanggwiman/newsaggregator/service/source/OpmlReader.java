package io.github.hwanggwiman.newsaggregator.service.source;

import io.github.hwanggwiman.newsaggregator.domain.Source;
import io.github.hwanggwiman.newsaggregator.domain.SourceLabels;
import io.github.hwanggwiman.newsaggregator.domain.SourceNames;
import io.github.hwanggwiman.newsaggregator.dto.OpmlImportResponse;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;

/**
 * OPML 파일에서 피드 후보를 꺼낸다. HTTP와 DB를 모르는 순수한 단계다 (OpmlService가 부른다).
 *
 * <p>읽기는 jsoup의 XML 파서: 이미 쓰는 라이브러리이고, 인코딩은 BOM과 XML 선언(EUC-KR, UTF-16 등)을 따른다.
 * DTD의 엔티티를 펼치지 않으므로 외부 엔티티(XXE)와 엔티티 폭탄이 통하지 않는다(테스트로 확인).
 *
 * <ul>
 *   <li>피드 = {@code body} 아래 {@code xmlUrl} 속성이 있는 {@code outline}. {@code type}은 보지 않는다
 *       (Atom도 type="rss"로 적는 리더가 많고, 없는 파일도 있다)</li>
 *   <li>주소는 등록과 같은 형태로 정리한다(앞뒤 공백 제거, 한글 도메인 punycode, http/https만). 아니면 건너뛴다</li>
 *   <li>이름 = title, 없으면 text ({@link SourceNames#suggest})</li>
 *   <li>라벨 = 피드를 감싼 폴더({@code xmlUrl}이 없는 outline)의 이름(바깥부터) + {@code category} 속성
 *       (OPML 2.0, 쉼표로 나눈 "/경로")의 마지막 부분. 등록 규칙에 맞지 않는 라벨은 버리고 최대 10개</li>
 *   <li>같은 주소는 하나로: 처음 나온 이름(없으면 다음 것), 라벨은 모두 합침. Feedly처럼 피드 하나를 여러 폴더에 넣으면
 *       폴더마다 다시 적는 리더가 있다. 우리 내보내기도 라벨마다 폴더에 넣으므로 다시 가져오면 라벨이 돌아온다</li>
 * </ul>
 *
 * <p>폴더를 재귀로 따라가지 않고 피드마다 조상을 거슬러 올라간다: 깊게 중첩된 파일에서 스택이 넘치지 않게.
 */
final class OpmlReader {

    /** 후보 + 건너뛴 항목이 이보다 많으면 거부한다. 잘라서 돌려주면 사용자가 모르는 사이에 일부 피드를 놓친다. */
    static final int MAX_ENTRIES = 500;

    record Candidate(String url, String name, List<String> labels) {
    }

    record Result(List<Candidate> feeds, List<OpmlImportResponse.Skipped> skipped) {
    }

    private OpmlReader() {
    }

    /** @throws InvalidOpmlException OPML이 아니거나 항목이 너무 많을 때 */
    static Result read(byte[] bytes) {
        Element body = body(parse(bytes));
        if (body == null) {
            return new Result(List.of(), List.of());
        }

        Map<String, Builder> feeds = new LinkedHashMap<>();
        List<OpmlImportResponse.Skipped> skipped = new ArrayList<>();
        for (Element outline : body.getElementsByTag("outline")) {
            if (!isFeed(outline)) {
                continue;   // 폴더
            }
            String rawUrl = outline.attr("xmlUrl").strip();
            String name = SourceNames.suggest(firstNonBlank(outline.attr("title"), outline.attr("text")));
            String url = Source.toAsciiHost(rawUrl);
            if (rawUrl.isEmpty()) {
                skipped.add(new OpmlImportResponse.Skipped(name, rawUrl, "피드 주소(xmlUrl)가 비어 있음"));
            } else if (!Source.isHttpUrl(url)) {
                skipped.add(new OpmlImportResponse.Skipped(name, rawUrl, "http/https 주소가 아님"));
            } else {
                Builder feed = feeds.computeIfAbsent(url, Builder::new);
                if (feed.name == null) {
                    feed.name = name;
                }
                feed.labels.addAll(labels(outline));
            }
            if (feeds.size() + skipped.size() > MAX_ENTRIES) {
                throw new InvalidOpmlException(
                        "OPML의 피드가 " + MAX_ENTRIES + "개를 넘습니다. 파일을 나눠서 가져오세요");
            }
        }
        return new Result(feeds.values().stream().map(Builder::build).toList(), List.copyOf(skipped));
    }

    private static Document parse(byte[] bytes) {
        try {
            // charset null: BOM → XML 선언의 encoding → UTF-8 순서로 판단
            return Jsoup.parse(new ByteArrayInputStream(bytes), null, "", Parser.xmlParser());
        } catch (IOException | IllegalArgumentException e) {
            // 메모리의 바이트라 IOException은 사실상 없다. 모르는 인코딩 이름 등은 IllegalArgumentException
            throw new InvalidOpmlException("OPML 파일을 읽을 수 없습니다");
        }
    }

    /** 최상위 요소가 opml인지 확인하고 body를 돌려준다. body가 없으면 null(피드 없음). */
    private static Element body(Document document) {
        Element root = document.children().first();
        if (root == null || !root.normalName().equals("opml")) {
            throw new InvalidOpmlException("OPML 파일이 아닙니다 (최상위 요소가 <opml>이 아님)");
        }
        for (Element child : root.children()) {
            if (child.normalName().equals("body")) {
                return child;
            }
        }
        return null;
    }

    /** 속성 이름은 대소문자를 가리지 않는다(jsoup attr). 값이 비어 있어도 속성이 있으면 피드(건너뛴 항목으로 알려 줌). */
    private static boolean isFeed(Element outline) {
        return outline.hasAttr("xmlUrl");
    }

    private static List<String> labels(Element feed) {
        List<String> raw = new ArrayList<>();
        // parents()는 가까운 조상부터. 바깥 폴더부터 넣으려고 뒤집는다
        for (Element parent : feed.parents().reversed()) {
            if (parent.normalName().equals("outline") && !isFeed(parent)) {
                raw.add(firstNonBlank(parent.attr("title"), parent.attr("text")));
            }
        }
        for (String path : feed.attr("category").split(",")) {
            String[] parts = path.split("/");
            for (int i = parts.length - 1; i >= 0; i--) {
                if (!parts[i].isBlank()) {
                    raw.add(parts[i]);
                    break;
                }
            }
        }
        List<String> labels = new ArrayList<>();
        for (String label : raw) {
            String normalized = SourceLabels.normalize(label);
            if (normalized != null && SourceLabels.problemOf(normalized) == null) {
                labels.add(normalized);
            }
        }
        return labels;
    }

    private static String firstNonBlank(String first, String second) {
        return first.isBlank() ? second : first;
    }

    private static final class Builder {
        private final String url;
        private String name;
        private final Set<String> labels = new LinkedHashSet<>();

        Builder(String url) {
            this.url = url;
        }

        Candidate build() {
            return new Candidate(url, name, labels.stream().limit(SourceLabels.MAX_PER_SOURCE).toList());
        }
    }
}

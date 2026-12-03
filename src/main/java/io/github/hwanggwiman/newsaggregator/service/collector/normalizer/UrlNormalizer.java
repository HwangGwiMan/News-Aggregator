package io.github.hwanggwiman.newsaggregator.service.collector.normalizer;

import java.net.IDN;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * 같은 기사를 가리키는 여러 표기의 URL을 하나의 정규화 URL(canonical URL)로 모은다.
 *
 * <p>정규화 URL은 중복 판별용이다. 기사 링크는 item.url에 보관한 원본을 쓰므로,
 * 정규화가 조금 과해도(예: http → https) 링크가 깨지지 않는다.
 *
 * <p>규칙 (순서대로 적용):
 * <ol>
 *   <li>앞뒤 공백 제거, http/https만 허용</li>
 *   <li>scheme과 host를 소문자로, 한글 도메인은 punycode로</li>
 *   <li>http를 https로 통일</li>
 *   <li>host 앞의 {@code www.} 제거</li>
 *   <li>기본 포트(http 80, https 443) 제거</li>
 *   <li>{@code #fragment} 제거</li>
 *   <li>추적용 쿼리 파라미터 제거</li>
 *   <li>남은 쿼리 파라미터를 이름순 정렬 (같은 이름끼리는 원래 순서 유지)</li>
 *   <li>경로 끝의 {@code /} 제거 (루트 {@code /}는 유지)</li>
 *   <li>{@code .}, {@code ..} 경로 정리</li>
 *   <li>퍼센트 인코딩 통일: 한글 등은 UTF-8로 인코딩, 16진수는 대문자, 인코딩이 필요 없는 문자는 디코딩</li>
 * </ol>
 */
@Component
public class UrlNormalizer {

    /** 이름이 정확히 일치하면 제거하는 추적용 파라미터. utm_* 는 접두어로 따로 처리한다. */
    private static final Set<String> TRACKING_PARAMS = Set.of(
            "fbclid", "gclid", "dclid", "msclkid", "yclid", "igshid", "mc_cid", "mc_eid", "_ga");

    private static final String TRACKING_PREFIX = "utm_";

    /** scheme://authority 나머지. host를 URI 파싱 전에 꺼내 한글 도메인을 punycode로 바꾸기 위해 쓴다. */
    private static final Pattern SCHEME_AND_AUTHORITY =
            Pattern.compile("^([a-zA-Z][a-zA-Z0-9+.-]*)://([^/?#]*)(.*)$");

    public String normalize(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new InvalidUrlException(rawUrl, "비어 있음");
        }
        URI uri = parse(rawUrl.strip());

        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw new InvalidUrlException(rawUrl, "http/https가 아님");
        }
        if (uri.getHost() == null || uri.getHost().isEmpty()) {
            throw new InvalidUrlException(rawUrl, "host 없음");
        }

        StringBuilder result = new StringBuilder("https://");
        result.append(normalizeHost(uri.getHost()));
        if (!isDefaultPort(scheme, uri.getPort())) {
            result.append(':').append(uri.getPort());
        }
        result.append(normalizePath(uri.getRawPath()));

        String query = normalizeQuery(uri.getRawQuery());
        if (!query.isEmpty()) {
            result.append('?').append(query);
        }
        // fragment는 붙이지 않는다.
        return result.toString();
    }

    private URI parse(String url) {
        Matcher matcher = SCHEME_AND_AUTHORITY.matcher(url);
        if (!matcher.matches()) {
            throw new InvalidUrlException(url, "절대 URL 형식이 아님");
        }
        String authority = matcher.group(2);
        String rest = matcher.group(3).replace(" ", "%20");
        try {
            // URI는 host에 한글을 허용하지 않으므로 먼저 punycode(xn--...)로 바꾼다.
            String asciiAuthority = IDN.toASCII(authority, IDN.ALLOW_UNASSIGNED);
            // normalize(): 경로의 ".", ".." 정리
            return new URI(matcher.group(1) + "://" + asciiAuthority + rest).normalize();
        } catch (URISyntaxException | IllegalArgumentException e) {
            throw new InvalidUrlException(url, "URL 형식 오류", e);
        }
    }

    private String normalizeHost(String host) {
        String lower = host.toLowerCase(Locale.ROOT);
        return lower.startsWith("www.") ? lower.substring(4) : lower;
    }

    private boolean isDefaultPort(String scheme, int port) {
        return port == -1
                || (scheme.equals("http") && port == 80)
                || (scheme.equals("https") && port == 443);
    }

    private String normalizePath(String rawPath) {
        if (rawPath == null || rawPath.isEmpty()) {
            return "/";
        }
        String path = normalizePercentEncoding(rawPath);
        int end = path.length();
        while (end > 1 && path.charAt(end - 1) == '/') {
            end--;
        }
        return path.substring(0, end);
    }

    private String normalizeQuery(String rawQuery) {
        if (rawQuery == null || rawQuery.isEmpty()) {
            return "";
        }
        List<String> params = new ArrayList<>();
        for (String param : rawQuery.split("&")) {
            if (param.isEmpty()) {
                continue;
            }
            String normalized = normalizePercentEncoding(param);
            if (!isTrackingParam(paramName(normalized))) {
                params.add(normalized);
            }
        }
        // List.sort는 안정 정렬이므로, 같은 이름(예: tag=a&tag=b)끼리는 원래 순서가 유지된다.
        params.sort(Comparator.comparing(UrlNormalizer::paramName));
        return String.join("&", params);
    }

    private static String paramName(String param) {
        int eq = param.indexOf('=');
        return eq < 0 ? param : param.substring(0, eq);
    }

    private boolean isTrackingParam(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.startsWith(TRACKING_PREFIX) || TRACKING_PARAMS.contains(lower);
    }

    /**
     * 같은 문자를 표현하는 여러 인코딩을 하나로 맞춘다. (RFC 3986 6.2.2)
     * 예: "/뉴스", "/%eb%89%b4%ec%8a%a4" → "/%EB%89%B4%EC%8A%A4", "/%7Euser" → "/~user"
     */
    private String normalizePercentEncoding(String raw) {
        StringBuilder out = new StringBuilder(raw.length());
        int i = 0;
        while (i < raw.length()) {
            char c = raw.charAt(i);
            if (c == '%' && isHex(raw, i + 1) && isHex(raw, i + 2)) {
                int value = Integer.parseInt(raw.substring(i + 1, i + 3), 16);
                if (isUnreserved(value)) {
                    out.append((char) value);
                } else {
                    appendEncoded(out, value);
                }
                i += 3;
            } else if (c > 0x7F) {
                // 한글 등 ASCII가 아닌 문자는 UTF-8 바이트로 인코딩한다.
                int codePoint = raw.codePointAt(i);
                for (byte b : new String(Character.toChars(codePoint)).getBytes(StandardCharsets.UTF_8)) {
                    appendEncoded(out, b & 0xFF);
                }
                i += Character.charCount(codePoint);
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    private static boolean isHex(String s, int index) {
        return index < s.length() && Character.digit(s.charAt(index), 16) >= 0;
    }

    /** RFC 3986의 unreserved 문자: 인코딩하지 않아도 의미가 같은 문자. */
    private static boolean isUnreserved(int c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                || c == '-' || c == '.' || c == '_' || c == '~';
    }

    private static void appendEncoded(StringBuilder out, int value) {
        out.append('%').append(String.format("%02X", value));
    }
}

package io.github.hwanggwiman.newsaggregator.service.collector.fetcher;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 공개 인터넷 주소로만 요청을 허용한다.
 *
 * <p>호스트를 DNS로 풀어 나온 주소 중 <b>하나라도</b> 공개 주소가 아니면 막는다. 공개/내부 주소를 섞어 돌려주는
 * DNS 응답으로 검사를 피하지 못하게 하기 위해서다.
 *
 * <p>해석은 JDK HttpClient와 같은 {@link InetAddress#getAllByName}으로 한다. JDK는 {@code 2130706433}이나
 * {@code 127.1}도 127.0.0.1로 읽고, {@code 0177.0.0.1}은 (8진수가 아니라) 177.0.0.1로 읽는다.
 * 검사와 실제 연결이 같은 해석기를 써야 이런 표기에서 둘의 판단이 갈리지 않는다. 문자열 패턴으로 막지 않는 이유다.
 *
 * <p>막을 때 예외 메시지에는 호스트만 넣고 풀린 주소는 넣지 않는다. 메시지는 미리보기 응답(detail)과
 * 소스의 last_error로 누구에게나 보이므로, 주소를 넣으면 내부 호스트 이름이 어떤 주소로 풀리는지 알아내는
 * 통로가 된다. 풀린 주소는 진단용으로 서버 로그에만 남긴다.
 *
 * <p>한계: 검사한 뒤 HttpClient가 연결하면서 DNS를 <b>따로</b> 푼다. JVM DNS 캐시(기본 30초)가 살아 있으면 둘이
 * 같은 결과를 쓰지만, 캐시가 만료되는 순간에 검사와 연결이 걸치면 그 사이 바뀐 DNS 응답(DNS rebinding)으로
 * 연결된다. JDK HttpClient는 클라이언트별로 해석기를 바꿀 수 없다. (실험 결과는 #28 댓글)
 */
public class PublicAddressPolicy implements OutboundAddressPolicy {

    private static final Logger log = LoggerFactory.getLogger(PublicAddressPolicy.class);

    /** 호스트 이름 → 주소들. 테스트에서 실제 DNS 없이 "공개/내부가 섞인 응답"을 만들려고 바꿔 넣는다. */
    @FunctionalInterface
    public interface HostResolver {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    /** 공개 주소가 아닌 IPv4 대역. */
    private static final List<Cidr> NON_PUBLIC_V4 = Cidr.parseAll(
            "0.0.0.0/8",        // "이 네트워크". 0.0.0.0으로 연결하면 자기 자신으로 가는 OS가 많다
            "10.0.0.0/8",       // 사설
            "100.64.0.0/10",    // CGNAT (통신사 내부망)
            "127.0.0.0/8",      // loopback
            "169.254.0.0/16",   // link-local. 클라우드 메타데이터(169.254.169.254)가 여기 있다
            "172.16.0.0/12",    // 사설
            "192.0.0.0/24",     // IETF 프로토콜 할당
            "192.168.0.0/16",   // 사설
            "198.18.0.0/15",    // 장비 성능 측정용
            "224.0.0.0/4",      // multicast
            "240.0.0.0/4");     // 예약 (255.255.255.255 브로드캐스트 포함)

    /** 공개 주소가 아닌 IPv6 대역. */
    private static final List<Cidr> NON_PUBLIC_V6 = Cidr.parseAll(
            "::/96",            // ::(미지정), ::1(loopback), 옛 IPv4-compatible(::a.b.c.d)
            "fc00::/7",         // 고유 로컬 (IPv6의 사설 주소)
            "fe80::/10",        // link-local
            "fec0::/10",        // 옛 site-local
            "ff00::/8");        // multicast

    /**
     * 안에 IPv4 주소를 품은 IPv6 대역: 품은 IPv4를 꺼내 다시 판단한다. (대역, IPv4가 시작하는 바이트 위치)
     * IPv4-mapped(::ffff:a.b.c.d)는 Java가 처음부터 Inet4Address로 바꿔 주지만, 직접 만든 경우를 대비해 함께 둔다.
     */
    private static final List<Embedded> EMBEDDED_V4 = List.of(
            new Embedded(Cidr.parse("::ffff:0:0/96"), 12),   // IPv4-mapped
            new Embedded(Cidr.parse("64:ff9b::/96"), 12),    // NAT64
            new Embedded(Cidr.parse("2002::/16"), 2));       // 6to4

    private final boolean allowPrivateAddresses;
    private final HostResolver resolver;

    public PublicAddressPolicy(boolean allowPrivateAddresses) {
        this(allowPrivateAddresses, InetAddress::getAllByName);
    }

    public PublicAddressPolicy(boolean allowPrivateAddresses, HostResolver resolver) {
        this.allowPrivateAddresses = allowPrivateAddresses;
        this.resolver = resolver;
    }

    @Override
    public void check(URI uri) throws IOException {
        if (allowPrivateAddresses) {
            return;
        }
        String host = uri.getHost();
        if (host == null) {
            throw new BlockedAddressException("호스트가 없는 주소라 요청하지 않음: " + uri);
        }
        // URI.getHost()는 IPv6를 [::1]처럼 대괄호째 돌려주는데, getAllByName은 그 형식도 받는다.
        for (InetAddress address : resolver.resolve(host)) {
            if (!isPublic(address)) {
                log.warn("내부 주소라 요청하지 않음: {} → {} ({})", host, address.getHostAddress(), uri);
                throw new BlockedAddressException("내부 주소라 요청하지 않음: " + host);
            }
        }
    }

    /** 공개 인터넷 주소인지. DNS를 쓰지 않는다. */
    public static boolean isPublic(InetAddress address) {
        byte[] bytes = address.getAddress();
        if (address instanceof Inet4Address) {
            return NON_PUBLIC_V4.stream().noneMatch(cidr -> cidr.contains(bytes));
        }
        if (address instanceof Inet6Address) {
            if (NON_PUBLIC_V6.stream().anyMatch(cidr -> cidr.contains(bytes))) {
                return false;
            }
            for (Embedded embedded : EMBEDDED_V4) {
                if (embedded.range().contains(bytes)) {
                    return isPublic(embedded.extract(bytes));
                }
            }
            return true;
        }
        return false;
    }

    /** 주소 대역 (예: 10.0.0.0/8). */
    private record Cidr(byte[] network, int prefixLength) {

        static List<Cidr> parseAll(String... cidrs) {
            return Arrays.stream(cidrs).map(Cidr::parse).toList();
        }

        static Cidr parse(String cidr) {
            int slash = cidr.indexOf('/');
            try {
                // 숫자 주소 문자열이라 DNS 조회는 일어나지 않는다.
                byte[] network = InetAddress.getByName(cidr.substring(0, slash)).getAddress();
                return new Cidr(network, Integer.parseInt(cidr.substring(slash + 1)));
            } catch (UnknownHostException e) {
                throw new IllegalArgumentException(cidr, e);
            }
        }

        /** 앞 prefixLength 비트가 같은지 비교한다. IPv4와 IPv6는 바이트 길이가 달라 서로 맞지 않는다. */
        boolean contains(byte[] address) {
            if (address.length != network.length) {
                return false;
            }
            int fullBytes = prefixLength / 8;
            for (int i = 0; i < fullBytes; i++) {
                if (address[i] != network[i]) {
                    return false;
                }
            }
            int remainingBits = prefixLength % 8;
            if (remainingBits == 0) {
                return true;
            }
            int mask = (0xFF << (8 - remainingBits)) & 0xFF;
            return (address[fullBytes] & mask) == (network[fullBytes] & mask);
        }
    }

    private record Embedded(Cidr range, int offset) {

        InetAddress extract(byte[] address) {
            try {
                return InetAddress.getByAddress(Arrays.copyOfRange(address, offset, offset + 4));
            } catch (UnknownHostException e) {
                throw new IllegalStateException(e); // 4바이트면 항상 만들 수 있다
            }
        }
    }
}

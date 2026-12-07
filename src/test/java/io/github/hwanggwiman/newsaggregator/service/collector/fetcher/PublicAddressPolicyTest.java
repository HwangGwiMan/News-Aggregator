package io.github.hwanggwiman.newsaggregator.service.collector.fetcher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 주소 판정. 숫자 주소 문자열은 InetAddress.getByName이 DNS 없이 바로 읽으므로 실제 네트워크를 쓰지 않는다.
 * 호스트 이름이 필요한 경우는 가짜 해석기를 넣는다.
 */
class PublicAddressPolicyTest {

    private static InetAddress ip(String literal) {
        try {
            return InetAddress.getByName(literal);
        } catch (UnknownHostException e) {
            throw new IllegalArgumentException(literal, e);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "0.0.0.0", "0.1.2.3",                       // 0.0.0.0/8
            "10.0.0.1", "10.255.255.255",               // 사설
            "100.64.0.1", "100.127.255.255",            // CGNAT
            "127.0.0.1", "127.255.255.254",             // loopback
            "169.254.169.254",                          // link-local (클라우드 메타데이터)
            "172.16.0.1", "172.31.255.255",             // 사설
            "192.0.0.8",                                // IETF 프로토콜 할당
            "192.168.0.1",                              // 사설
            "198.18.0.1", "198.19.255.255",             // 성능 측정용
            "224.0.0.1", "239.255.255.250",             // multicast
            "240.0.0.1", "255.255.255.255",             // 예약, 브로드캐스트
            "::", "::1",                                // 미지정, loopback
            "::127.0.0.1",                              // 옛 IPv4-compatible
            "fc00::1", "fd12:3456::1",                  // 고유 로컬
            "fe80::1", "fec0::1",                       // link-local, 옛 site-local
            "ff02::1",                                  // multicast
            "::ffff:127.0.0.1", "::ffff:10.0.0.1",      // IPv4-mapped
            "64:ff9b::a00:1",                           // NAT64로 감싼 10.0.0.1
            "2002:7f00:1::1",                           // 6to4로 감싼 127.0.0.1
    })
    void nonPublicAddresses(String literal) {
        assertThat(PublicAddressPolicy.isPublic(ip(literal))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "1.1.1.1", "8.8.8.8", "223.255.255.255",
            // 막는 대역의 바로 바깥
            "9.255.255.255", "11.0.0.0", "100.63.255.255", "100.128.0.0", "172.15.255.255", "172.32.0.0",
            "192.0.1.1", "192.167.255.255", "192.169.0.0", "198.17.255.255", "198.20.0.0",
            "2606:4700:4700::1111", "2001:4860:4860::8888",
            "64:ff9b::808:808",                         // NAT64로 감싼 8.8.8.8
            "2002:808:808::1",                          // 6to4로 감싼 8.8.8.8
    })
    void publicAddresses(String literal) {
        assertThat(PublicAddressPolicy.isPublic(ip(literal))).isTrue();
    }

    @Test
    void ipv4MappedBytesAreReadAsIpv4ByJava() {
        // ::ffff:127.0.0.1을 16바이트로 직접 만들어도 Java는 Inet4Address(127.0.0.1)로 바꾼다. 그래서 IPv4 규칙을 탄다.
        byte[] mapped = {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, (byte) 0xFF, (byte) 0xFF, 127, 0, 0, 1};
        InetAddress address;
        try {
            address = InetAddress.getByAddress(mapped);
        } catch (UnknownHostException e) {
            throw new IllegalStateException(e);
        }

        assertThat(address).isInstanceOf(Inet4Address.class);
        assertThat(PublicAddressPolicy.isPublic(address)).isFalse();
    }

    // ---- check(URI) ----

    @Test
    void blocksWhenAnyResolvedAddressIsNotPublic() {
        // 공개 주소와 내부 주소를 섞어 돌려주는 DNS. 하나라도 내부면 막는다.
        PublicAddressPolicy policy = new PublicAddressPolicy(false,
                host -> new InetAddress[] {ip("93.184.215.14"), ip("10.0.0.5")});

        assertThatThrownBy(() -> policy.check(URI.create("https://mixed.example/rss")))
                .isInstanceOf(BlockedAddressException.class)
                .hasMessageContaining("mixed.example")
                // 메시지는 미리보기 응답·last_error로 누구에게나 보인다. 풀린 주소는 로그에만 남기고 넣지 않는다.
                .hasMessageNotContaining("10.0.0.5")
                .hasMessageNotContaining("93.184.215.14");
    }

    @Test
    void allowsWhenAllResolvedAddressesArePublic() {
        PublicAddressPolicy policy = new PublicAddressPolicy(false,
                host -> new InetAddress[] {ip("93.184.215.14"), ip("2606:2800:21f:cb07:6820:80da:af6b:8b2c")});

        assertThatCode(() -> policy.check(URI.create("https://news.example/rss"))).doesNotThrowAnyException();
    }

    @Test
    void passesHostNameToResolver() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        PublicAddressPolicy policy = new PublicAddressPolicy(false, host -> {
            calls.incrementAndGet();
            assertThat(host).isEqualTo("news.example");
            return new InetAddress[] {ip("8.8.8.8")};
        });

        policy.check(URI.create("https://news.example:8443/a?b=c"));

        assertThat(calls).hasValue(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://127.0.0.1:8080/",
            "http://[::1]:8080/",
            "http://169.254.169.254/latest/meta-data/",
            // JDK는 아래 표기도 127.0.0.1로 읽는다. HttpClient도 같은 해석기를 쓰므로 검사도 같은 결과를 내야 한다.
            "http://2130706433/",
            "http://127.1/",
    })
    void blocksAddressLiteralsWithRealResolver(String url) {
        PublicAddressPolicy policy = new PublicAddressPolicy(false);

        assertThatThrownBy(() -> policy.check(URI.create(url))).isInstanceOf(BlockedAddressException.class);
    }

    @Test
    void blocksUriWithoutHost() {
        PublicAddressPolicy policy = new PublicAddressPolicy(false);

        assertThatThrownBy(() -> policy.check(URI.create("file:/etc/passwd")))
                .isInstanceOf(BlockedAddressException.class);
    }

    @Test
    void allowPrivateAddressesSkipsResolution() {
        AtomicInteger calls = new AtomicInteger();
        PublicAddressPolicy policy = new PublicAddressPolicy(true, host -> {
            calls.incrementAndGet();
            return new InetAddress[] {ip("127.0.0.1")};
        });

        assertThatCode(() -> policy.check(URI.create("http://localhost:8080/"))).doesNotThrowAnyException();
        assertThat(calls).hasValue(0);
    }
}

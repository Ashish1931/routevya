package com.busbooking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class ClientIpResolverTest {

    @Test
    void ignoresXForwardedForWhenPeerIsUntrusted() {
        ClientIpResolver resolver = new ClientIpResolver(List.of());
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("198.51.100.10");
        req.addHeader("X-Forwarded-For", "203.0.113.5");

        assertThat(resolver.resolve(req)).isEqualTo("198.51.100.10");
    }

    @Test
    void ignoresXForwardedForWhenPeerDoesNotMatchConfiguredProxy() {
        ClientIpResolver resolver = new ClientIpResolver(List.of("10.0.0.0/8"));
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("198.51.100.10");
        req.addHeader("X-Forwarded-For", "203.0.113.5");

        assertThat(resolver.resolve(req)).isEqualTo("198.51.100.10");
    }

    @Test
    void honorsXForwardedForWhenDirectPeerIsTrustedIpv4ProxyAndPeelsRightToLeft() {
        ClientIpResolver resolver = new ClientIpResolver(List.of("10.0.0.0/8", "172.16.0.1"));
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("10.1.2.3");
        // Client spoofed 192.0.2.99 on the far left; trusted edge proxy saw real client 203.0.113.42
        req.addHeader("X-Forwarded-For", "192.0.2.99, 203.0.113.42, 172.16.0.1");

        assertThat(resolver.resolve(req)).isEqualTo("203.0.113.42");
    }

    @Test
    void fallsBackToRemoteAddrWhenForwardedChainContainsMalformedToken() {
        ClientIpResolver resolver = new ClientIpResolver(List.of("10.0.0.0/8"));
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("10.0.0.5");
        req.addHeader("X-Forwarded-For", "203.0.113.42, not-an-ip");

        assertThat(resolver.resolve(req)).isEqualTo("10.0.0.5");
    }

    @Test
    void fallsBackToRemoteAddrWhenAllForwardedEntriesAreTrusted() {
        ClientIpResolver resolver = new ClientIpResolver(List.of("10.0.0.0/8"));
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("10.0.0.5");
        req.addHeader("X-Forwarded-For", "10.0.0.2, 10.0.0.3");

        assertThat(resolver.resolve(req)).isEqualTo("10.0.0.5");
    }

    @Test
    void handlesIpv6AndNormalizesEquivalentRepresentations() {
        ClientIpResolver resolver = new ClientIpResolver(List.of("fc00::/7"));
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("fd00::1");
        req.addHeader("X-Forwarded-For", "2001:0db8:0000:0000::0001");

        assertThat(resolver.resolve(req)).isEqualTo("2001:db8:0:0:0:0:0:1");
    }

    @Test
    void normalizesIpv4MappedIpv6Addresses() {
        ClientIpResolver resolver = new ClientIpResolver(List.of("127.0.0.1"));
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("::ffff:127.0.0.1");
        req.addHeader("X-Forwarded-For", "::ffff:203.0.113.9");

        assertThat(resolver.resolve(req)).isEqualTo("203.0.113.9");
    }

    @Test
    void normalizesIpv4MappedIpv6CidrsCorrectly() {
        ClientIpResolver resolver = new ClientIpResolver(List.of("::ffff:10.0.0.0/104", "::ffff:0ac0:0001/128"));

        // Matches dotted IPv4 inside ::ffff:10.0.0.0/104 (normalized to 10.0.0.0/8)
        MockHttpServletRequest ipv4Peer = new MockHttpServletRequest();
        ipv4Peer.setRemoteAddr("10.5.6.7");
        ipv4Peer.addHeader("X-Forwarded-For", "203.0.113.20");
        assertThat(resolver.resolve(ipv4Peer)).isEqualTo("203.0.113.20");

        // Matches mapped IPv6 inside ::ffff:10.0.0.0/104
        MockHttpServletRequest mappedPeer = new MockHttpServletRequest();
        mappedPeer.setRemoteAddr("::ffff:10.9.8.7");
        mappedPeer.addHeader("X-Forwarded-For", "203.0.113.21");
        assertThat(resolver.resolve(mappedPeer)).isEqualTo("203.0.113.21");

        // Matches hex-encoded mapped /128 proxy (::ffff:0ac0:0001 == 10.192.0.1)
        MockHttpServletRequest hexPeer = new MockHttpServletRequest();
        hexPeer.setRemoteAddr("10.192.0.1");
        hexPeer.addHeader("X-Forwarded-For", "203.0.113.22");
        assertThat(resolver.resolve(hexPeer)).isEqualTo("203.0.113.22");

        // Outside mapped CIDR -> ignores X-Forwarded-For
        MockHttpServletRequest outside = new MockHttpServletRequest();
        outside.setRemoteAddr("11.0.0.1");
        outside.addHeader("X-Forwarded-For", "203.0.113.23");
        assertThat(resolver.resolve(outside)).isEqualTo("11.0.0.1");

        // Pure IPv6 address must never match an IPv4-mapped CIDR
        MockHttpServletRequest pureIpv6 = new MockHttpServletRequest();
        pureIpv6.setRemoteAddr("2001:db8::1");
        pureIpv6.addHeader("X-Forwarded-For", "203.0.113.24");
        assertThat(pureIpv6.getRemoteAddr()).isEqualTo("2001:db8::1");
        assertThat(resolver.resolve(pureIpv6)).isEqualTo("2001:db8:0:0:0:0:0:1");
    }

    @Test
    void rejectsInvalidIpv4MappedIpv6CidrPrefixes() {
        assertThatThrownBy(() -> new ClientIpResolver(List.of("::ffff:10.0.0.0/24")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("96 and 128");
        assertThatThrownBy(() -> new ClientIpResolver(List.of("::ffff:10.0.0.0/95")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClientIpResolver(List.of("::ffff:10.0.0.0/129")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsHostnameOrInvalidCidrInTrustedProxyConfiguration() {
        assertThatThrownBy(() -> new ClientIpResolver(List.of("proxy.internal")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClientIpResolver(List.of("10.0.0.0/33")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClientIpResolver(List.of("2001:db8::/129")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

package tech.xingyunqi.template.platform.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class ClientIpsTest {

    private static MockHttpServletRequest request(String remote, String forwarded) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(remote);
        if (forwarded != null) {
            request.addHeader("X-Forwarded-For", forwarded);
        }
        return request;
    }

    @Test
    void usesRemoteAddressWithoutTrustedProxies() {
        assertThat(new ClientIps("0").resolve(request("10.0.0.1", "1.1.1.1"))).isEqualTo("10.0.0.1");
        assertThat(new ClientIps("").resolve(request("10.0.0.1", "1.1.1.1"))).isEqualTo("10.0.0.1");
    }

    @Test
    void takesForwardedAddressCountingHopsFromTheRight() {
        MockHttpServletRequest request = request("10.0.0.2", "6.6.6.6, 1.1.1.1, 10.0.0.1");
        assertThat(new ClientIps("1").resolve(request)).isEqualTo("10.0.0.1");
        assertThat(new ClientIps("2").resolve(request)).isEqualTo("1.1.1.1");
        assertThat(new ClientIps("9").resolve(request)).isEqualTo("6.6.6.6");
    }

    @Test
    void skipsTrustedCidrsFromTheRight() {
        ClientIps ips = new ClientIps("10.0.0.0/8, fd00::/8");
        assertThat(ips.resolve(request("10.0.0.2", "6.6.6.6, 1.1.1.1, 10.0.0.1")))
                .isEqualTo("1.1.1.1");
        assertThat(ips.resolve(request("fd00::1", "2001:db8::5"))).isEqualTo("2001:db8::5");
        assertThat(ips.resolve(request("10.0.0.2", "10.0.0.3"))).isEqualTo("10.0.0.3");
    }

    @Test
    void groupsIpv6SubjectsByPrefix64() {
        assertThat(ClientIps.subject("2001:db8:1:2:3:4:5:6")).isEqualTo("ip:2001:db8:1:2::/64");
        assertThat(ClientIps.subject("2001:0db8:0000:0000:ffff::1")).isEqualTo("ip:2001:db8::/64");
        assertThat(ClientIps.subject("192.168.1.10")).isEqualTo("ip:192.168.1.10");
        assertThat(ClientIps.subject("unknown")).isEqualTo("ip:unknown");
    }
}

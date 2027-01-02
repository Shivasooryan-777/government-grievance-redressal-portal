package com.college.grievanceportal.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class ClientAddressTest {

    @Test
    @DisplayName("Uses Cloudflare's header and ignores the one visitors can fake")
    void usesTrustedHeader() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.1");
        request.addHeader("X-Forwarded-For", "1.2.3.4");
        assertEquals("10.0.0.1", ClientAddress.of(request));

        request.addHeader("CF-Connecting-IP", "203.0.113.5");
        assertEquals("203.0.113.5", ClientAddress.of(request));
    }

    @Test
    @DisplayName("Changing the second half of an IPv6 address does not look like a new visitor")
    void groupsIpv6() {
        assertEquals(from("2001:db8:1:2::1"), from("2001:db8:1:2:aaaa:bbbb:cccc:dddd"));
        assertNotEquals(from("2001:db8:1:2::1"), from("2001:db8:1:3::1"));
        assertEquals("not:an:address", from("not:an:address"));
    }

    private String from(String address) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("CF-Connecting-IP", address);
        return ClientAddress.of(request);
    }
}

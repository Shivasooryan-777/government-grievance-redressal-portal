package com.college.grievanceportal.controller;

import jakarta.servlet.http.HttpServletRequest;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.HexFormat;

/**
 * Finds the internet address a request came from.
 */
final class ClientAddress {

    /**
     * Render serves every request through Cloudflare, which sets this header itself.
     * X-Forwarded-For is not used because the visitor can put anything in it.
     */
    private static final String CLOUDFLARE_HEADER = "CF-Connecting-IP";

    private ClientAddress() {
    }

    static String of(HttpServletRequest request) {
        String address = request.getHeader(CLOUDFLARE_HEADER);
        return groupIpv6(address == null || address.isBlank() ? request.getRemoteAddr() : address.trim());
    }

    /**
     * One IPv6 connection can use a practically endless number of addresses that share the same first half,
     * so only that half identifies it. Other addresses are returned unchanged.
     */
    private static String groupIpv6(String address) {
        if (!address.contains(":") || !address.matches("[0-9a-fA-F:.]{2,45}")) {
            return address;
        }
        try {
            byte[] bytes = InetAddress.getByName(address).getAddress();
            return bytes.length == 16 ? HexFormat.of().formatHex(bytes, 0, 8) : address;
        } catch (UnknownHostException e) {
            return address;
        }
    }
}

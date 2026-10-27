package com.dataagent.common.util;

import com.dataagent.common.exception.BizException;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;

public final class UrlValidator {

    /**
     * 工具类私有构造，禁止实例化。
     */
    private UrlValidator() {
    }

    /**
     * 校验 HTTP/HTTPS 基础 URL 格式，并阻止指向内网或回环地址。
     *
     * @param baseUrl 待校验的基础 URL，为空时跳过
     */
    public static void validateHttpBaseUrl(String baseUrl) {
        if (baseUrl == null || baseUrl.isBlank()) {
            return;
        }
        URI uri;
        try {
            uri = URI.create(baseUrl.trim());
        } catch (IllegalArgumentException e) {
            throw new BizException("invalid baseUrl: " + baseUrl);
        }
        String scheme = uri.getScheme();
        if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
            throw new BizException("baseUrl must use http or https scheme");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new BizException("baseUrl must include a host");
        }
        blockPrivateHost(uri.getHost());
    }

    /**
     * 拒绝解析为私有、链路本地或回环地址的主机名。
     *
     * @param host 主机名或 IP
     */
    private static void blockPrivateHost(String host) {
        if ("localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host) || "::1".equals(host)) {
            return;
        }
        try {
            InetAddress address = InetAddress.getByName(host);
            if (address.isAnyLocalAddress() || address.isLoopbackAddress()
                    || address.isLinkLocalAddress() || address.isSiteLocalAddress()) {
                throw new BizException("baseUrl must not target private or loopback addresses");
            }
        } catch (UnknownHostException e) {
            throw new BizException("baseUrl host cannot be resolved: " + host);
        }
    }
}

package com.wisedata.common.context;

public record UserContext(Long userId, String username, boolean platformAdmin) {
}
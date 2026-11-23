package com.wisedata.common.context;

import java.util.Set;

public record ProjectAuthContext(String roleCode, Set<String> permissions) {
}
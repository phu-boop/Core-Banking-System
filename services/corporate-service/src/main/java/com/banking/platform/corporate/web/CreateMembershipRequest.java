package com.banking.platform.corporate.web;

import java.util.UUID;

public record CreateMembershipRequest(UUID userId, String roleCode) {}

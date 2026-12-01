package com.banking.platform.party.application;

import java.util.UUID;

public record UpdatePartyCommand(String displayName, UUID managingBranchId, long version) {}

package com.devfalco.nummia.bill.dto;

import java.util.List;

public record BillListResponse(List<BillResponse> bills, BillSummary summary) {
}

package com.supplychain.module.purchase.support;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StoreAllocationParserTest {

    @Test
    void parseShouldReadStoreAllocations() {
        List<StoreAllocation> allocations = StoreAllocationParser.parse(
                "[{\"storeId\":1,\"storeName\":\"门店A\",\"quantity\":30},"
                        + "{\"storeId\":2,\"storeName\":\"门店B\",\"quantity\":12.5}]");

        assertEquals(2, allocations.size());
        StoreAllocation first = allocations.get(0);
        assertEquals(1L, first.getStoreId());
        assertEquals("门店A", first.getStoreName());
        assertEquals(0, new BigDecimal("30").compareTo(first.getQuantity()));
        assertEquals("", first.getStoreAddress());
        assertEquals(0, new BigDecimal("12.5").compareTo(allocations.get(1).getQuantity()));
    }

    @Test
    void parseShouldReturnEmptyListForBlankInput() {
        assertTrue(StoreAllocationParser.parse(null).isEmpty());
        assertTrue(StoreAllocationParser.parse("").isEmpty());
        assertTrue(StoreAllocationParser.parse(" ").isEmpty());
    }

    @Test
    void parseShouldReturnEmptyListForMalformedJson() {
        assertTrue(StoreAllocationParser.parse("[{\"storeId\":]").isEmpty());
    }

    @Test
    void parseShouldKeepNullQuantity() {
        List<StoreAllocation> allocations = StoreAllocationParser.parse(
                "[{\"storeId\":1,\"storeName\":\"门店A\"}]");
        assertEquals(1, allocations.size());
        assertNull(allocations.get(0).getQuantity());
    }
}

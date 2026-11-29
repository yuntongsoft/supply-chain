package com.supplychain.module.wms.support;

import com.supplychain.module.wms.dto.WmsInboundItemDTO;
import com.supplychain.module.wms.dto.WmsInboundOrderDTO;
import com.supplychain.module.wms.dto.WmsOutboundItemDTO;
import com.supplychain.module.wms.dto.WmsOutboundOrderDTO;
import com.supplychain.module.wms.dto.WmsStocktakeItemDTO;
import com.supplychain.module.wms.dto.WmsStocktakeOrderDTO;
import com.supplychain.module.wms.dto.WmsTransferItemDTO;
import com.supplychain.module.wms.dto.WmsTransferOrderDTO;

import java.util.List;

/**
 * 门店端单据响应抹掉成本金额：门店只看数量，进价与成本仅在管理端可见
 *
 * @author supply-chain
 * @since 2026-11-29
 */
public final class WmsStoreViewSupport {

    private WmsStoreViewSupport() {
    }

    public static void maskOutboundList(List<WmsOutboundOrderDTO> orders) {
        if (orders != null) {
            orders.forEach(WmsStoreViewSupport::maskOutbound);
        }
    }

    public static void maskOutbound(WmsOutboundOrderDTO order) {
        if (order == null) {
            return;
        }
        order.setTotalAmount(null);
        if (order.getItems() != null) {
            order.getItems().forEach(WmsStoreViewSupport::maskOutboundItem);
        }
    }

    private static void maskOutboundItem(WmsOutboundItemDTO item) {
        item.setUnitPrice(null);
        item.setAmount(null);
    }

    public static void maskInboundList(List<WmsInboundOrderDTO> orders) {
        if (orders != null) {
            orders.forEach(WmsStoreViewSupport::maskInbound);
        }
    }

    public static void maskInbound(WmsInboundOrderDTO order) {
        if (order == null) {
            return;
        }
        order.setTotalAmount(null);
        if (order.getItems() != null) {
            order.getItems().forEach(WmsStoreViewSupport::maskInboundItem);
        }
    }

    private static void maskInboundItem(WmsInboundItemDTO item) {
        item.setUnitPrice(null);
        item.setAmount(null);
    }

    public static void maskTransferList(List<WmsTransferOrderDTO> orders) {
        if (orders != null) {
            orders.forEach(WmsStoreViewSupport::maskTransfer);
        }
    }

    public static void maskTransfer(WmsTransferOrderDTO order) {
        if (order == null) {
            return;
        }
        order.setTotalAmount(null);
        if (order.getItems() != null) {
            order.getItems().forEach(WmsStoreViewSupport::maskTransferItem);
        }
    }

    private static void maskTransferItem(WmsTransferItemDTO item) {
        item.setUnitPrice(null);
        item.setAmount(null);
    }

    public static void maskStocktakeList(List<WmsStocktakeOrderDTO> orders) {
        if (orders != null) {
            orders.forEach(WmsStoreViewSupport::maskStocktake);
        }
    }

    public static void maskStocktake(WmsStocktakeOrderDTO order) {
        if (order == null) {
            return;
        }
        order.setProfitAmount(null);
        order.setLossAmount(null);
        order.setDiffAmount(null);
        if (order.getItems() != null) {
            order.getItems().forEach(WmsStoreViewSupport::maskStocktakeItem);
        }
    }

    private static void maskStocktakeItem(WmsStocktakeItemDTO item) {
        item.setUnitPrice(null);
        item.setDiffAmount(null);
    }
}
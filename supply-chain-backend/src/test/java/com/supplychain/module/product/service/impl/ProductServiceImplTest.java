package com.supplychain.module.product.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.supplychain.module.product.entity.Product;
import com.supplychain.module.product.mapper.ProductCategoryMapper;
import com.supplychain.module.product.mapper.ProductMapper;
import com.supplychain.module.product.mapper.ProductSupplierBindingMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * 商品更新单元测试：更新按 null 跳过字段，保质期清空需要显式写回
 *
 * @author supply-chain
 * @since 2026-12-13
 */
@ExtendWith(MockitoExtension.class)
class ProductServiceImplTest {

    @Mock
    private ProductMapper productMapper;
    @Mock
    private ProductCategoryMapper productCategoryMapper;
    @Mock
    private ProductSupplierBindingMapper productSupplierBindingMapper;

    /**
     * 脱离 MyBatis-Plus 容器时 lambda 列缓存不会装填，
     * LambdaUpdateWrapper.set 解析列名会直接抛「can not find lambda cache」
     */
    @BeforeAll
    static void installColumnCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        LambdaUtils.installCache(TableInfoHelper.initTableInfo(assistant, Product.class));
    }

    @Test
    void updateShouldClearValidDaysWhenNull() {
        ProductServiceImpl service = new ProductServiceImpl(
                productMapper, productCategoryMapper, productSupplierBindingMapper);
        Product product = new Product();
        product.setId(1L);
        product.setProductName("牛奶");

        service.update(product);

        verify(productMapper).updateById(product);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<Product>> wrapperCaptor =
                ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(productMapper).update(isNull(), wrapperCaptor.capture());
        LambdaUpdateWrapper<Product> wrapper = wrapperCaptor.getValue();
        assertTrue(wrapper.getSqlSet().contains("valid_days"));
        assertTrue(wrapper.getParamNameValuePairs().containsValue(null));
    }

    @Test
    void updateShouldNotTouchValidDaysWhenProvided() {
        ProductServiceImpl service = new ProductServiceImpl(
                productMapper, productCategoryMapper, productSupplierBindingMapper);
        Product product = new Product();
        product.setId(1L);
        product.setValidDays(30);

        service.update(product);

        verify(productMapper).updateById(product);
        verify(productMapper, never()).update(any(), any());
    }
}

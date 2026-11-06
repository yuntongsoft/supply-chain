/*
 Navicat Premium Dump SQL

 Source Server         : 127.0.0.1
 Source Server Type    : MySQL
 Source Server Version : 80045 (8.0.45)
 Source Host           : 127.0.0.1:3306
 Source Schema         : supply_chain

 Target Server Type    : MySQL
 Target Server Version : 80045 (8.0.45)
 File Encoding         : 65001

 Date: 16/06/2026 18:06:26
*/

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ----------------------------
-- Table structure for demand_aggregate
-- ----------------------------
DROP TABLE IF EXISTS `demand_aggregate`;
CREATE TABLE `demand_aggregate`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '汇总ID',
  `aggregate_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '汇总编号',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '汇总说明',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_aggregate_no`(`aggregate_no` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 57 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '需求汇总表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of demand_aggregate
-- ----------------------------
INSERT INTO `demand_aggregate` VALUES (54, 'AGGF0C1BBB5475442EC', NULL, '2026-06-15 14:17:38', '2026-06-15 14:17:38', 0);
INSERT INTO `demand_aggregate` VALUES (55, 'AGG612515FB767649E8', NULL, '2026-06-15 14:18:36', '2026-06-15 14:18:36', 0);
INSERT INTO `demand_aggregate` VALUES (56, 'AGG4C712542C71B49DC', NULL, '2026-06-15 14:18:39', '2026-06-15 14:18:39', 0);

-- ----------------------------
-- Table structure for demand_aggregate_item
-- ----------------------------
DROP TABLE IF EXISTS `demand_aggregate_item`;
CREATE TABLE `demand_aggregate_item`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '汇总明细ID',
  `aggregate_id` bigint NOT NULL COMMENT '需求汇总ID',
  `product_id` bigint NOT NULL COMMENT '商品ID',
  `product_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '商品名称',
  `product_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '商品编码',
  `specification` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '规格',
  `unit` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '单位',
  `total_quantity` decimal(10, 2) NOT NULL COMMENT '汇总总数量',
  `inquiry_status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '询价状态：0-待询价 1-已询价 2-已采购',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  `request_item_id` bigint NULL DEFAULT NULL COMMENT '要货单明细ID（关联purchase_request_item）',
  `request_id` bigint NULL DEFAULT NULL COMMENT '要货单ID（关联purchase_request）',
  `store_id` bigint NULL DEFAULT NULL COMMENT '门店ID（关联store）',
  `store_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '门店名称',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_aggregate`(`aggregate_id` ASC) USING BTREE,
  INDEX `idx_product`(`product_id` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 148 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '需求汇总明细表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of demand_aggregate_item
-- ----------------------------
INSERT INTO `demand_aggregate_item` VALUES (138, 54, 1, '农夫山泉矿泉水', 'P0001', '550ml*24瓶', 'BOX', 100.00, '1', '2026-06-15 14:17:38', '2026-06-15 14:17:38', 0, 141, 71, 1, '北京朝阳门店');
INSERT INTO `demand_aggregate_item` VALUES (139, 54, 2, '可口可乐', 'P0002', '330ml*24罐', 'BOX', 50.00, '1', '2026-06-15 14:17:38', '2026-06-15 14:17:38', 0, 142, 71, 1, '北京朝阳门店');
INSERT INTO `demand_aggregate_item` VALUES (140, 54, 3, '乐事薯片原味', 'P0003', '75g*12包', 'BOX', 200.00, '1', '2026-06-15 14:17:38', '2026-06-15 14:17:38', 0, 143, 71, 1, '北京朝阳门店');
INSERT INTO `demand_aggregate_item` VALUES (141, 55, 6, '维达纸巾', 'P0006', '3层*10包', 'BOX', 200.00, '1', '2026-06-15 14:18:36', '2026-06-15 14:18:36', 0, 145, 73, 1, '北京朝阳门店');
INSERT INTO `demand_aggregate_item` VALUES (142, 55, 7, '金龙鱼调和油', 'P0007', '5L*4桶', 'BOX', 100.00, '1', '2026-06-15 14:18:36', '2026-06-15 14:18:36', 0, 146, 73, 1, '北京朝阳门店');
INSERT INTO `demand_aggregate_item` VALUES (143, 56, 1, '农夫山泉矿泉水', 'P0001', '550ml*24瓶', 'BOX', 200.00, '1', '2026-06-15 14:18:39', '2026-06-15 14:18:39', 0, 147, 74, 2, '北京海淀门店');
INSERT INTO `demand_aggregate_item` VALUES (144, 56, 2, '可口可乐', 'P0002', '330ml*24罐', 'BOX', 50.00, '1', '2026-06-15 14:18:39', '2026-06-15 14:18:39', 0, 148, 74, 2, '北京海淀门店');
INSERT INTO `demand_aggregate_item` VALUES (145, 56, 3, '乐事薯片原味', 'P0003', '75g*12包', 'BOX', 100.00, '1', '2026-06-15 14:18:39', '2026-06-15 14:18:39', 0, 149, 74, 2, '北京海淀门店');
INSERT INTO `demand_aggregate_item` VALUES (146, 56, 4, '奥利奥饼干', 'P0004', '388g*12盒', 'BOX', 300.00, '1', '2026-06-15 14:18:39', '2026-06-15 14:18:39', 0, 150, 74, 2, '北京海淀门店');
INSERT INTO `demand_aggregate_item` VALUES (147, 56, 5, '蓝月亮洗衣液', 'P0005', '3kg*4瓶', 'BOX', 200.00, '1', '2026-06-15 14:18:39', '2026-06-15 14:18:39', 0, 151, 74, 2, '北京海淀门店');

-- ----------------------------
-- Table structure for file_storage_config
-- ----------------------------
DROP TABLE IF EXISTS `file_storage_config`;
CREATE TABLE `file_storage_config`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `name` varchar(63) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '配置名',
  `storage` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '存储器类型：local/minio/oss/cos',
  `code` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL DEFAULT NULL COMMENT '存储器编号',
  `remark` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL DEFAULT NULL COMMENT '备注',
  `master` bit(1) NOT NULL DEFAULT b'0' COMMENT '是否为主配置：0-否 1-是',
  `config` varchar(4096) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '存储配置（JSON格式）',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除：0-未删除 1-已删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_name`(`name` ASC) USING BTREE,
  INDEX `idx_storage`(`storage` ASC) USING BTREE,
  INDEX `idx_master`(`master` ASC) USING BTREE,
  INDEX `idx_deleted`(`deleted` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 7 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '文件存储配置表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of file_storage_config
-- ----------------------------
INSERT INTO `file_storage_config` VALUES (1, '本地存储', 'LOCAL', 'local_01', '本地文件存储配置', b'1', '{\"domain\":\"http://localhost:8081/api/admin/file/file/preview/\",\"basePath\":\"./data/cache/\"}', '2026-06-04 13:54:09', '2026-06-10 10:08:37', 0);

-- ----------------------------
-- Table structure for file_upload_info
-- ----------------------------
DROP TABLE IF EXISTS `file_upload_info`;
CREATE TABLE `file_upload_info`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `url` varchar(512) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL DEFAULT NULL COMMENT '文件访问地址',
  `size` bigint NULL DEFAULT NULL COMMENT '文件大小，单位字节',
  `filename` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL DEFAULT NULL COMMENT '文件名称',
  `original_filename` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL DEFAULT NULL COMMENT '原始文件名',
  `base_path` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL DEFAULT NULL COMMENT '基础存储路径',
  `path` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL DEFAULT NULL COMMENT '存储路径',
  `ext` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL DEFAULT NULL COMMENT '文件扩展名',
  `content_type` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL DEFAULT NULL COMMENT 'MIME类型',
  `platform` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL DEFAULT NULL COMMENT '存储平台',
  `th_url` varchar(512) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL DEFAULT NULL COMMENT '缩略图访问路径',
  `th_filename` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL DEFAULT NULL COMMENT '缩略图名称',
  `th_size` bigint NULL DEFAULT NULL COMMENT '缩略图大小，单位字节',
  `th_content_type` bigint NULL DEFAULT NULL COMMENT '缩略图MIME类型',
  `object_id` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL DEFAULT NULL COMMENT '文件所属对象id',
  `object_type` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL DEFAULT NULL COMMENT '文件所属对象类型，例如用户头像，评价图片',
  `metadata` text CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL COMMENT '文件元数据',
  `user_metadata` text CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL COMMENT '文件用户元数据',
  `th_metadata` text CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL COMMENT '缩略图元数据',
  `th_user_metadata` text CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL COMMENT '缩略图用户元数据',
  `attr` text CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL COMMENT '附加属性',
  `file_acl` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL DEFAULT NULL COMMENT '文件ACL',
  `th_file_acl` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL DEFAULT NULL COMMENT '缩略图文件ACL',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除：0-未删除 1-已删除',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NULL DEFAULT NULL COMMENT '状态',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_object_type_time`(`object_type` ASC, `status` ASC, `create_time` ASC) USING BTREE,
  INDEX `idx_object_id_time`(`object_id` ASC, `status` ASC, `create_time` ASC) USING BTREE,
  INDEX `idx_status_time`(`status` ASC, `create_time` ASC) USING BTREE,
  INDEX `idx_filename`(`filename` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 109 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_bin COMMENT = '系统文件记录' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of file_upload_info
-- ----------------------------

-- ----------------------------
-- Table structure for inquiry_order
-- ----------------------------
DROP TABLE IF EXISTS `inquiry_order`;
CREATE TABLE `inquiry_order`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '询价单ID',
  `inquiry_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '询价单编号',
  `aggregate_id` bigint NULL DEFAULT NULL COMMENT '需求汇总ID',
  `deadline` datetime NULL DEFAULT NULL COMMENT '报价截止时间',
  `valid_days` int NULL DEFAULT 7 COMMENT '询价有效期(天)',
  `supply_requirement` text CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL COMMENT '供货要求',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '备注说明',
  `inquiry_mode` tinyint NULL DEFAULT 0 COMMENT '询价方式: 0-自动 1-手动',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '询价状态',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  `expire_time` datetime NULL DEFAULT NULL COMMENT '失效时间（报价截止后自动失效）',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_inquiry_no`(`inquiry_no` ASC) USING BTREE,
  INDEX `idx_aggregate`(`aggregate_id` ASC) USING BTREE,
  INDEX `idx_status`(`status` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 72 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '询价单表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of inquiry_order
-- ----------------------------
INSERT INTO `inquiry_order` VALUES (69, 'INQ8FAEC7BC4B234D1B', 54, '2026-06-30 00:00:00', 7, '保证产品质量', NULL, 0, '3', '2026-06-15 14:33:59', '2026-06-15 14:33:59', 0, NULL);
INSERT INTO `inquiry_order` VALUES (70, 'INQ96623601A69F4428', 54, '2026-06-30 00:00:00', 7, '保证产品品质', NULL, 0, '3', '2026-06-15 14:34:36', '2026-06-15 14:34:36', 0, NULL);
INSERT INTO `inquiry_order` VALUES (71, 'INQC67CE1169D354803', 56, '2026-06-30 00:00:00', 7, '保证产品品质', NULL, 1, '3', '2026-06-15 14:35:02', '2026-06-15 14:35:02', 0, NULL);

-- ----------------------------
-- Table structure for inquiry_order_item
-- ----------------------------
DROP TABLE IF EXISTS `inquiry_order_item`;
CREATE TABLE `inquiry_order_item`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '明细ID',
  `inquiry_id` bigint NOT NULL COMMENT '询价单ID',
  `product_id` bigint NOT NULL COMMENT '商品ID',
  `product_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '商品名称',
  `product_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '商品编码',
  `specification` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '规格',
  `unit` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '单位',
  `quantity` decimal(10, 2) NOT NULL COMMENT '询价数量',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  `aggregate_item_ids` varchar(2048) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '报价明细ID（关联quote_item）',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_inquiry`(`inquiry_id` ASC) USING BTREE,
  INDEX `idx_product`(`product_id` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 130 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '询价单明细表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of inquiry_order_item
-- ----------------------------
INSERT INTO `inquiry_order_item` VALUES (123, 69, 1, '农夫山泉矿泉水', 'P0001', '550ml*24瓶', 'BOX', 300.00, '2026-06-15 14:33:59', '2026-06-15 14:33:59', 0, '[138,143]');
INSERT INTO `inquiry_order_item` VALUES (124, 69, 2, '可口可乐', 'P0002', '330ml*24罐', 'BOX', 100.00, '2026-06-15 14:33:59', '2026-06-15 14:33:59', 0, '[139,144]');
INSERT INTO `inquiry_order_item` VALUES (125, 70, 3, '乐事薯片原味', 'P0003', '75g*12包', 'BOX', 300.00, '2026-06-15 14:34:36', '2026-06-15 14:34:36', 0, '[140,145]');
INSERT INTO `inquiry_order_item` VALUES (126, 70, 4, '奥利奥饼干', 'P0004', '388g*12盒', 'BOX', 300.00, '2026-06-15 14:34:36', '2026-06-15 14:34:36', 0, '[146]');
INSERT INTO `inquiry_order_item` VALUES (127, 71, 5, '蓝月亮洗衣液', 'P0005', '3kg*4瓶', 'BOX', 200.00, '2026-06-15 14:35:02', '2026-06-15 14:55:25', 0, '[147]');
INSERT INTO `inquiry_order_item` VALUES (128, 71, 6, '维达纸巾', 'P0006', '3层*10包', 'BOX', 200.00, '2026-06-15 14:35:02', '2026-06-15 14:55:43', 0, '[141]');
INSERT INTO `inquiry_order_item` VALUES (129, 71, 7, '金龙鱼调和油', 'P0007', '5L*4桶', 'BOX', 100.00, '2026-06-15 14:35:02', '2026-06-15 14:55:49', 0, '[142]');

-- ----------------------------
-- Table structure for product
-- ----------------------------
DROP TABLE IF EXISTS `product`;
CREATE TABLE `product`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '商品ID',
  `product_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '商品编码',
  `product_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '商品名称',
  `brand` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '品牌',
  `specification` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '规格型号',
  `unit` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '单位',
  `category_id` bigint NULL DEFAULT NULL COMMENT '所属分类ID',
  `reference_price` decimal(10, 2) NULL DEFAULT NULL COMMENT '参考进价',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '商品状态: 0-上架 1-下架',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_product_code`(`product_code` ASC, (IF(`deleted` = 0, 0, NULL))) USING BTREE,
  INDEX `idx_category`(`category_id` ASC) USING BTREE,
  INDEX `idx_status`(`status` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 14 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '商品表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of product
-- ----------------------------
INSERT INTO `product` VALUES (1, 'P0001', '农夫山泉矿泉水', '农夫山泉', '550ml*24瓶', 'BOX', 7, 18.00, '0', '畅销款', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product` VALUES (2, 'P0002', '可口可乐', '可口可乐', '330ml*24罐', 'BOX', 7, 45.00, '0', '畅销款', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product` VALUES (3, 'P0003', '乐事薯片原味', '乐事', '75g*12包', 'BOX', 6, 38.00, '0', '休闲零食', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product` VALUES (4, 'P0004', '奥利奥饼干', '奥利奥', '388g*12盒', 'BOX', 6, 58.00, '0', '畅销款', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product` VALUES (5, 'P0005', '蓝月亮洗衣液', '蓝月亮', '3kg*4瓶', 'BOX', 8, 85.00, '0', '清洁用品', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product` VALUES (6, 'P0006', '维达纸巾', '维达', '3层*10包', 'BOX', 9, 32.00, '0', '热销', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product` VALUES (7, 'P0007', '金龙鱼调和油', '金龙鱼', '5L*4桶', 'BOX', 5, 180.00, '0', '粮油', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product` VALUES (8, 'P0008', '海天酱油', '海天', '1.9L*6瓶', 'BOX', 5, 68.00, '0', '调味品', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product` VALUES (9, 'P0009', '红富士苹果', '国产', '10斤装', 'BOX', 10, 45.00, '0', '生鲜', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product` VALUES (10, 'P0010', '有机西兰花', '有机', '500g', 'PIECE', 11, 8.00, '0', '蔬菜', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product` VALUES (11, 'P0011', '蒙牛纯牛奶', '蒙牛', '250ml*24盒', 'BOX', 7, 58.00, '0', '乳制品', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product` VALUES (12, 'P0012', '益达口香糖', '益达', '56g*6瓶', 'BOX', 6, 42.00, '0', '零食', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);

-- ----------------------------
-- Table structure for product_category
-- ----------------------------
DROP TABLE IF EXISTS `product_category`;
CREATE TABLE `product_category`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '分类ID',
  `category_code` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '分类编码',
  `category_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '分类名称',
  `parent_id` bigint NULL DEFAULT 0 COMMENT '父分类ID',
  `level` int NULL DEFAULT 1 COMMENT '层级: 1-一级 2-二级 3-三级',
  `sort_order` int NULL DEFAULT 0 COMMENT '排序号',
  `icon` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '图标',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '状态: 0-启用 1-禁用',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_parent`(`parent_id` ASC) USING BTREE,
  INDEX `idx_level`(`level` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 14 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '商品分类表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of product_category
-- ----------------------------
INSERT INTO `product_category` VALUES (1, 'ALL', '全部商品', 0, 1, 1, 'Goods', '0', '2026-05-30 15:44:54', '2026-05-30 18:04:48', 0);
INSERT INTO `product_category` VALUES (2, 'FOOD', '食品饮料', 0, 1, 2, 'Food', '0', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product_category` VALUES (3, 'DAILY', '日用品', 0, 1, 3, 'ShoppingCart', '0', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product_category` VALUES (4, 'FRESH', '生鲜果蔬', 0, 1, 4, 'Apple', '0', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product_category` VALUES (5, 'GRAIN', '粮油调味', 0, 1, 5, 'Wheat', '0', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product_category` VALUES (6, 'SNACK', '休闲零食', 2, 2, 1, 'Cookie', '0', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product_category` VALUES (7, 'BEVERAGE', '饮料', 2, 2, 2, 'Coffee', '0', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product_category` VALUES (8, 'CLEANING', '清洁用品', 3, 2, 1, 'Sparkles', '0', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product_category` VALUES (9, 'PERSONAL', '个人护理', 3, 2, 2, 'Heart', '0', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product_category` VALUES (10, 'FRUIT', '水果', 4, 2, 1, 'Cherry', '0', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product_category` VALUES (11, 'VEGETABLE', '蔬菜', 4, 2, 2, 'Carrot', '0', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);

-- ----------------------------
-- Table structure for product_supplier_binding
-- ----------------------------
DROP TABLE IF EXISTS `product_supplier_binding`;
CREATE TABLE `product_supplier_binding`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '绑定ID',
  `product_id` bigint NOT NULL COMMENT '商品ID',
  `supplier_id` bigint NOT NULL COMMENT '供应商ID',
  `supplier_type` tinyint NULL DEFAULT 0 COMMENT '供应商类型: 0-主供 1-备选',
  `supply_price` decimal(10, 2) NULL DEFAULT NULL COMMENT '供货价',
  `supply_cycle` int NULL DEFAULT NULL COMMENT '供货周期(天)',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '状态: 0-启用 1-禁用',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_product_supplier`(`product_id` ASC, `supplier_id` ASC, (IF(`deleted` = 0, 0, NULL))) USING BTREE,
  INDEX `idx_supplier`(`supplier_id` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 25 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '商品供应商绑定表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of product_supplier_binding
-- ----------------------------
INSERT INTO `product_supplier_binding` VALUES (1, 1, 1, 0, 16.50, 2, '0', '主供应商', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product_supplier_binding` VALUES (2, 1, 4, 1, 17.00, 3, '0', '备选供应商', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product_supplier_binding` VALUES (3, 2, 1, 0, 42.00, 2, '0', '主供应商', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product_supplier_binding` VALUES (4, 3, 1, 0, 35.00, 2, '0', '主供应商', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product_supplier_binding` VALUES (5, 3, 5, 1, 36.00, 3, '0', '备选供应商', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product_supplier_binding` VALUES (6, 4, 1, 0, 55.00, 2, '0', '主供应商', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product_supplier_binding` VALUES (7, 5, 2, 0, 80.00, 3, '0', '主供应商', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product_supplier_binding` VALUES (8, 6, 2, 0, 30.00, 2, '0', '主供应商', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product_supplier_binding` VALUES (9, 7, 3, 0, 170.00, 5, '0', '主供应商', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product_supplier_binding` VALUES (10, 8, 3, 0, 65.00, 3, '0', '主供应商', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product_supplier_binding` VALUES (11, 9, 4, 0, 42.00, 1, '0', '主供应商', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product_supplier_binding` VALUES (12, 10, 4, 0, 7.50, 1, '0', '主供应商', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product_supplier_binding` VALUES (13, 11, 1, 0, 55.00, 2, '0', '主供应商', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `product_supplier_binding` VALUES (14, 12, 5, 0, 39.00, 2, '0', '主供应商', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);

-- ----------------------------
-- Table structure for purchase_order
-- ----------------------------
DROP TABLE IF EXISTS `purchase_order`;
CREATE TABLE `purchase_order`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '采购单ID',
  `order_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '采购单编号',
  `inquiry_id` bigint NULL DEFAULT NULL COMMENT '询价单ID',
  `quote_id` bigint NULL DEFAULT NULL COMMENT '中标报价单ID',
  `supplier_id` bigint NOT NULL COMMENT '供应商ID',
  `supplier_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '供应商名称',
  `total_amount` decimal(12, 2) NULL DEFAULT NULL COMMENT '采购总金额',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '采购单状态',
  `delivery_time` datetime NULL DEFAULT NULL COMMENT '交货时间',
  `delivery_requirement` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '配送要求',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  `delivery_mode` tinyint NULL DEFAULT 0 COMMENT '配送模式: 0-直配 1-集采集配',
  `cross_dock` tinyint NULL DEFAULT 0 COMMENT '是否越库分拣: 0-否 1-是',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_order_no`(`order_no` ASC) USING BTREE,
  UNIQUE INDEX `uk_inquiry_supplier`(`inquiry_id` ASC, `supplier_id` ASC, (IF(`deleted` = 0, 0, NULL))) USING BTREE,
  INDEX `idx_supplier`(`supplier_id` ASC) USING BTREE,
  INDEX `idx_inquiry`(`inquiry_id` ASC) USING BTREE,
  INDEX `idx_status`(`status` ASC) USING BTREE,
  INDEX `idx_deleted_create_time`(`deleted` ASC, `create_time` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 41 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '采购单表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of purchase_order
-- ----------------------------
INSERT INTO `purchase_order` VALUES (36, 'PO2683A46AC8374BA8', 71, 113, 2, '上海恒通日用品有限公司', 140000.00, '5', NULL, NULL, NULL, '2026-06-15 14:57:46', '2026-06-15 15:45:49', 0, 1, 0);
INSERT INTO `purchase_order` VALUES (37, 'PO5FBA9DBA7B754755', 71, 114, 3, '广州华南粮油有限公司', 25000.00, '0', NULL, NULL, NULL, '2026-06-15 14:57:46', '2026-06-15 14:57:46', 0, 1, 0);
INSERT INTO `purchase_order` VALUES (38, 'PODC7294CE427B46FE', 70, 111, 1, '北京鑫源食品有限公司', 100000.00, '8', NULL, NULL, NULL, '2026-06-15 15:19:15', '2026-06-15 15:44:00', 0, 1, 0);
INSERT INTO `purchase_order` VALUES (39, 'POB2B50F81B3904054', 70, 112, 5, '杭州旺旺零食有限公司', 30000.00, '5', NULL, NULL, NULL, '2026-06-15 15:19:15', '2026-06-15 15:45:45', 0, 1, 0);
INSERT INTO `purchase_order` VALUES (40, 'PO380F42F2B4594F30', 69, 109, 1, '北京鑫源食品有限公司', 40000.00, '6', NULL, NULL, '赔偿处理：赔偿金额 20000.00 元。供应商做出补偿性赔款', '2026-06-15 15:23:01', '2026-06-15 15:40:54', 0, 1, 0);

-- ----------------------------
-- Table structure for purchase_order_abnormal
-- ----------------------------
DROP TABLE IF EXISTS `purchase_order_abnormal`;
CREATE TABLE `purchase_order_abnormal`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '异常ID',
  `order_id` bigint NOT NULL COMMENT '采购单ID',
  `abnormal_type` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '异常类型',
  `description` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '异常描述',
  `handle_method` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '处理方式: 0-线上沟通 1-终止重采 2-其他',
  `handle_result` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '处理结果',
  `operator_id` bigint NULL DEFAULT NULL COMMENT '操作人ID',
  `operator_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '操作人名称',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  `abnormal_status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '异常状态: 0-待处理 1-处理中 2-已解决 3-已关闭 4-已升级',
  `evidence_images` varchar(2000) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '证据图片(JSON数组)',
  `evidence_files` varchar(2000) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '证据文件(JSON数组)',
  `supplier_response` text CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL COMMENT '供应商回复',
  `supplier_response_time` datetime NULL DEFAULT NULL COMMENT '供应商回复时间',
  `admin_remark` text CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL COMMENT '管理员备注',
  `admin_handle_time` datetime NULL DEFAULT NULL COMMENT '管理员处理时间',
  `refund_amount` decimal(10, 2) NULL DEFAULT 0.00 COMMENT '退款金额',
  `compensation_amount` decimal(10, 2) NULL DEFAULT 0.00 COMMENT '赔偿金额',
  `resolve_time` datetime NULL DEFAULT NULL COMMENT '解决时间',
  `resolve_method` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '解决方式',
  `escalation_count` int NULL DEFAULT 0 COMMENT '升级次数',
  `last_escalation_time` datetime NULL DEFAULT NULL COMMENT '最后升级时间',
  `store_id` bigint NULL DEFAULT NULL COMMENT '门店ID（可为空，门店上报异常时有值，管理员/系统主动标记异常时为空）',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_order`(`order_id` ASC) USING BTREE,
  INDEX `idx_abnormal_status`(`abnormal_status` ASC) USING BTREE,
  INDEX `idx_create_time`(`create_time` ASC) USING BTREE,
  INDEX `idx_store_time`(`store_id` ASC, `deleted` ASC, `create_time` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 16 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '采购异常处理表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of purchase_order_abnormal
-- ----------------------------
INSERT INTO `purchase_order_abnormal` VALUES (14, 40, 'QUALITY_ISSUE', '[管理员标记] 商品存在质量问题', '0', NULL, 0, '系统', '2026-06-15 15:38:36', '2026-06-15 15:38:36', 0, '2', NULL, NULL, '补偿20000', '2026-06-15 15:39:59', '供应商做出补偿性赔款', '2026-06-15 15:40:55', 0.00, 20000.00, '2026-06-15 15:40:55', '4', 0, NULL, NULL);
INSERT INTO `purchase_order_abnormal` VALUES (15, 38, 'QUALITY_ISSUE', '存在商品质量问题', '0', NULL, 2, '李四', '2026-06-15 15:44:00', '2026-06-15 15:44:00', 0, '0', NULL, NULL, NULL, NULL, NULL, NULL, 0.00, 0.00, NULL, NULL, 0, NULL, 2);

-- ----------------------------
-- Table structure for purchase_order_fulfillment
-- ----------------------------
DROP TABLE IF EXISTS `purchase_order_fulfillment`;
CREATE TABLE `purchase_order_fulfillment`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '履约ID',
  `order_id` bigint NOT NULL COMMENT '采购单ID',
  `stage` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '履约阶段: 0-配货中 1-配货完成 2-已发货',
  `tracking_no` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '物流单号',
  `courier_company` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '快递公司',
  `delivery_time` datetime NULL DEFAULT NULL COMMENT '发货时间',
  `delivery_proof` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '发货凭证(图片URL)',
  `packing_video` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '打包视频(视频URL)',
  `stockout_remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '缺货备注',
  `operator_id` bigint NULL DEFAULT NULL COMMENT '操作人ID',
  `operator_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '操作人名称',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  `store_id` bigint NULL DEFAULT NULL COMMENT '门店ID',
  `delivery_type` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '配送方式（继承自报价单：EXPRESS-快递配送, LOGISTICS-物流配送, SELF_PICKUP-自提, DOOR_TO_DOOR-送货上门）',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_order`(`order_id` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 121 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '采购履约进度表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of purchase_order_fulfillment
-- ----------------------------
INSERT INTO `purchase_order_fulfillment` VALUES (104, 36, '0', NULL, NULL, NULL, NULL, NULL, NULL, 1, '超级管理员', '2026-06-15 14:57:46', '2026-06-15 14:57:46', 0, NULL, NULL);
INSERT INTO `purchase_order_fulfillment` VALUES (105, 37, '0', NULL, NULL, NULL, NULL, NULL, NULL, 1, '超级管理员', '2026-06-15 14:57:46', '2026-06-15 14:57:46', 0, NULL, NULL);
INSERT INTO `purchase_order_fulfillment` VALUES (106, 38, '0', NULL, NULL, NULL, NULL, NULL, NULL, 1, '超级管理员', '2026-06-15 15:19:15', '2026-06-15 15:19:15', 0, NULL, NULL);
INSERT INTO `purchase_order_fulfillment` VALUES (107, 39, '0', NULL, NULL, NULL, NULL, NULL, NULL, 1, '超级管理员', '2026-06-15 15:19:15', '2026-06-15 15:19:15', 0, NULL, NULL);
INSERT INTO `purchase_order_fulfillment` VALUES (108, 40, '0', NULL, NULL, NULL, NULL, NULL, NULL, 1, '超级管理员', '2026-06-15 15:23:01', '2026-06-15 15:23:01', 0, NULL, NULL);
INSERT INTO `purchase_order_fulfillment` VALUES (109, 40, '0', NULL, NULL, NULL, NULL, NULL, '', 1, '刘强', '2026-06-15 15:26:13', '2026-06-15 15:26:13', 0, NULL, NULL);
INSERT INTO `purchase_order_fulfillment` VALUES (110, 40, '2', NULL, NULL, '2026-06-15 15:26:29', '准时送达', '', NULL, 1, '刘强', '2026-06-15 15:26:29', '2026-06-15 15:26:29', 0, 1, 'LOGISTICS');
INSERT INTO `purchase_order_fulfillment` VALUES (111, 40, '2', NULL, NULL, '2026-06-15 15:26:29', '准时送达', '', NULL, 1, '刘强', '2026-06-15 15:26:29', '2026-06-15 15:26:29', 0, 2, 'LOGISTICS');
INSERT INTO `purchase_order_fulfillment` VALUES (112, 38, '0', NULL, NULL, NULL, NULL, NULL, '', 1, '刘强', '2026-06-15 15:26:36', '2026-06-15 15:26:36', 0, NULL, NULL);
INSERT INTO `purchase_order_fulfillment` VALUES (113, 38, '2', NULL, NULL, '2026-06-15 15:27:04', '准时送达', '', NULL, 1, '刘强', '2026-06-15 15:27:03', '2026-06-15 15:27:03', 0, 1, 'LOGISTICS');
INSERT INTO `purchase_order_fulfillment` VALUES (114, 38, '2', NULL, NULL, '2026-06-15 15:27:04', '准时送达', '', NULL, 1, '刘强', '2026-06-15 15:27:03', '2026-06-15 15:27:03', 0, 2, 'LOGISTICS');
INSERT INTO `purchase_order_fulfillment` VALUES (115, 36, '0', NULL, NULL, NULL, NULL, NULL, '', 2, '陈刚', '2026-06-15 15:27:53', '2026-06-15 15:27:53', 0, NULL, NULL);
INSERT INTO `purchase_order_fulfillment` VALUES (116, 36, '2', NULL, NULL, '2026-06-15 15:28:13', '准时送货上门', '', NULL, 2, '陈刚', '2026-06-15 15:28:12', '2026-06-15 15:28:12', 0, 1, 'DOOR_TO_DOOR');
INSERT INTO `purchase_order_fulfillment` VALUES (117, 36, '2', NULL, NULL, '2026-06-15 15:28:13', '准时送货上门', '', NULL, 2, '陈刚', '2026-06-15 15:28:12', '2026-06-15 15:28:12', 0, 2, 'DOOR_TO_DOOR');
INSERT INTO `purchase_order_fulfillment` VALUES (118, 39, '0', NULL, NULL, NULL, NULL, NULL, '', 5, '吴涛', '2026-06-15 15:28:40', '2026-06-15 15:28:40', 0, NULL, NULL);
INSERT INTO `purchase_order_fulfillment` VALUES (119, 39, '2', '65892564852456', '顺丰速运', '2026-06-15 15:32:35', '', '', NULL, 5, '吴涛', '2026-06-15 15:32:34', '2026-06-15 15:32:34', 0, 1, 'EXPRESS');
INSERT INTO `purchase_order_fulfillment` VALUES (120, 39, '2', '58645264879515', '顺丰速运', '2026-06-15 15:32:35', '', '', NULL, 5, '吴涛', '2026-06-15 15:32:34', '2026-06-15 15:32:34', 0, 2, 'EXPRESS');

-- ----------------------------
-- Table structure for purchase_order_item
-- ----------------------------
DROP TABLE IF EXISTS `purchase_order_item`;
CREATE TABLE `purchase_order_item`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '明细ID',
  `order_id` bigint NOT NULL COMMENT '采购单ID',
  `quote_item_id` bigint NULL DEFAULT NULL COMMENT '报价明细ID（关联quote_item，用于追溯中标来源）',
  `store_id` bigint NULL DEFAULT NULL COMMENT '门店ID',
  `store_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '门店名称',
  `product_id` bigint NOT NULL COMMENT '商品ID',
  `product_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '商品名称',
  `product_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '商品编码',
  `specification` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '规格',
  `unit` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '单位',
  `quantity` decimal(10, 2) NOT NULL COMMENT '采购数量',
  `unit_price` decimal(10, 2) NULL DEFAULT NULL COMMENT '采购单价',
  `subtotal` decimal(12, 2) NULL DEFAULT NULL COMMENT '小计金额',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  `store_address` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '门店地址',
  `picking_status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '明细履约状态（0-未配货/待收货，1-已收货，2-部分收货，3-异常）',
  `picked_quantity` decimal(10, 2) NULL DEFAULT NULL COMMENT '实际配货数量',
  `actual_shipped_quantity` decimal(10, 2) NULL DEFAULT NULL COMMENT '实际发货数量',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_order`(`order_id` ASC) USING BTREE,
  INDEX `idx_order_store`(`order_id` ASC, `store_id` ASC) USING BTREE,
  INDEX `idx_store`(`store_id` ASC) USING BTREE,
  INDEX `idx_quote_item`(`quote_item_id` ASC) USING BTREE,
  INDEX `idx_product`(`product_id` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 97 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '采购单明细表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of purchase_order_item
-- ----------------------------
INSERT INTO `purchase_order_item` VALUES (85, 36, 204, 2, '北京海淀门店', 5, '蓝月亮洗衣液', 'P0005', '3kg*4瓶', 'BOX', 200.00, 500.00, 100000.00, '2026-06-15 14:57:46', '2026-06-15 15:44:24', 0, '北京市海淀区中关村大街1号', '1', 200.00, NULL);
INSERT INTO `purchase_order_item` VALUES (86, 36, 205, 1, '北京朝阳门店', 6, '维达纸巾', 'P0006', '3层*10包', 'BOX', 200.00, 200.00, 40000.00, '2026-06-15 14:57:46', '2026-06-15 15:45:49', 0, '北京市朝阳区建国路88号', '1', 200.00, NULL);
INSERT INTO `purchase_order_item` VALUES (87, 37, 206, 1, '北京朝阳门店', 7, '金龙鱼调和油', 'P0007', '5L*4桶', 'BOX', 100.00, 250.00, 25000.00, '2026-06-15 14:57:46', '2026-06-15 14:57:46', 0, '北京市朝阳区建国路88号', '0', 0.00, NULL);
INSERT INTO `purchase_order_item` VALUES (88, 38, 202, 1, '北京朝阳门店', 3, '乐事薯片原味', 'P0003', '75g*12包', 'BOX', 100.00, 250.00, 25000.00, '2026-06-15 15:19:15', '2026-06-15 15:45:43', 0, '北京市朝阳区建国路88号', '1', 100.00, NULL);
INSERT INTO `purchase_order_item` VALUES (89, 38, 202, 2, '北京海淀门店', 3, '乐事薯片原味', 'P0003', '75g*12包', 'BOX', 100.00, 250.00, 25000.00, '2026-06-15 15:19:15', '2026-06-15 15:44:00', 0, '北京市海淀区中关村大街1号', '3', 0.00, NULL);
INSERT INTO `purchase_order_item` VALUES (90, 38, 203, 2, '北京海淀门店', 4, '奥利奥饼干', 'P0004', '388g*12盒', 'BOX', 200.00, 250.00, 50000.00, '2026-06-15 15:19:15', '2026-06-15 15:44:00', 0, '北京市海淀区中关村大街1号', '3', 0.00, NULL);
INSERT INTO `purchase_order_item` VALUES (91, 39, 207, 1, '北京朝阳门店', 3, '乐事薯片原味', 'P0003', '75g*12包', 'BOX', 100.00, 300.00, 30000.00, '2026-06-15 15:19:15', '2026-06-15 15:45:45', 0, '北京市朝阳区建国路88号', '1', 100.00, NULL);
INSERT INTO `purchase_order_item` VALUES (92, 39, 207, 2, '北京海淀门店', 3, '乐事薯片原味', 'P0003', '75g*12包', 'BOX', 0.00, 300.00, 0.00, '2026-06-15 15:19:15', '2026-06-15 15:44:19', 0, '北京市海淀区中关村大街1号', '1', 0.00, NULL);
INSERT INTO `purchase_order_item` VALUES (93, 40, 200, 1, '北京朝阳门店', 1, '农夫山泉矿泉水', 'P0001', '550ml*24瓶', 'BOX', 34.00, 200.00, 6800.00, '2026-06-15 15:23:01', '2026-06-15 15:38:36', 0, '北京市朝阳区建国路88号', '3', 0.00, NULL);
INSERT INTO `purchase_order_item` VALUES (94, 40, 200, 2, '北京海淀门店', 1, '农夫山泉矿泉水', 'P0001', '550ml*24瓶', 'BOX', 66.00, 200.00, 13200.00, '2026-06-15 15:23:01', '2026-06-15 15:38:36', 0, '北京市海淀区中关村大街1号', '3', 0.00, NULL);
INSERT INTO `purchase_order_item` VALUES (95, 40, 201, 1, '北京朝阳门店', 2, '可口可乐', 'P0002', '330ml*24罐', 'BOX', 50.00, 200.00, 10000.00, '2026-06-15 15:23:01', '2026-06-15 15:38:36', 0, '北京市朝阳区建国路88号', '3', 0.00, NULL);
INSERT INTO `purchase_order_item` VALUES (96, 40, 201, 2, '北京海淀门店', 2, '可口可乐', 'P0002', '330ml*24罐', 'BOX', 50.00, 200.00, 10000.00, '2026-06-15 15:23:01', '2026-06-15 15:38:36', 0, '北京市海淀区中关村大街1号', '3', 0.00, NULL);

-- ----------------------------
-- Table structure for purchase_request
-- ----------------------------
DROP TABLE IF EXISTS `purchase_request`;
CREATE TABLE `purchase_request`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '要货单ID',
  `request_no` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '要货单编号',
  `store_id` bigint NOT NULL COMMENT '门店ID',
  `store_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '门店名称',
  `expected_arrival_time` datetime NULL DEFAULT NULL COMMENT '期望到货时间',
  `urgent_level` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '紧急程度',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '备注说明',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '单据状态',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  `aggregated` tinyint NULL DEFAULT 0 COMMENT '是否已汇总（0-未汇总，1-已汇总）',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_request_no`(`request_no` ASC) USING BTREE,
  INDEX `idx_store`(`store_id` ASC) USING BTREE,
  INDEX `idx_status`(`status` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 75 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '要货单表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of purchase_request
-- ----------------------------
INSERT INTO `purchase_request` VALUES (71, 'PR2066403177975848960', 1, '北京朝阳门店', '2026-07-15 00:00:00', 'NORMAL', '日常正常补货', '1', '2026-06-15 14:11:24', '2026-06-15 14:17:38', 0, 1);
INSERT INTO `purchase_request` VALUES (72, 'PR2066403382196510720', 1, '北京朝阳门店', '2026-06-18 00:00:00', 'URGENT', '临时缺货，加急采购', '2', '2026-06-15 14:12:12', '2026-06-15 14:18:31', 0, 0);
INSERT INTO `purchase_request` VALUES (73, 'PR2066403619455705088', 1, '北京朝阳门店', '2026-06-17 00:00:00', 'EMERGENCY', '加急货，需求量大', '1', '2026-06-15 14:13:09', '2026-06-15 14:18:36', 0, 1);
INSERT INTO `purchase_request` VALUES (74, 'PR2066404383947300864', 2, '北京海淀门店', '2026-07-15 00:00:00', 'NORMAL', '正常时间采购，不是很紧急', '1', '2026-06-15 14:16:11', '2026-06-15 14:18:39', 0, 1);

-- ----------------------------
-- Table structure for purchase_request_item
-- ----------------------------
DROP TABLE IF EXISTS `purchase_request_item`;
CREATE TABLE `purchase_request_item`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '明细ID',
  `request_id` bigint NOT NULL COMMENT '要货单ID',
  `product_id` bigint NOT NULL COMMENT '商品ID',
  `product_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '商品名称',
  `product_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '商品编码',
  `specification` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '规格',
  `unit` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '单位',
  `quantity` decimal(10, 2) NOT NULL COMMENT '要货数量',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  `reference_price` decimal(10, 2) NULL DEFAULT NULL COMMENT '参考进价',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_request`(`request_id` ASC) USING BTREE,
  INDEX `idx_product`(`product_id` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 152 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '要货单明细表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of purchase_request_item
-- ----------------------------
INSERT INTO `purchase_request_item` VALUES (141, 71, 1, '农夫山泉矿泉水', 'P0001', '550ml*24瓶', 'BOX', 100.00, '', '2026-06-15 14:11:24', '2026-06-15 14:11:24', 0, 18.00);
INSERT INTO `purchase_request_item` VALUES (142, 71, 2, '可口可乐', 'P0002', '330ml*24罐', 'BOX', 50.00, '', '2026-06-15 14:11:24', '2026-06-15 14:11:24', 0, 45.00);
INSERT INTO `purchase_request_item` VALUES (143, 71, 3, '乐事薯片原味', 'P0003', '75g*12包', 'BOX', 200.00, '', '2026-06-15 14:11:24', '2026-06-15 14:11:24', 0, 38.00);
INSERT INTO `purchase_request_item` VALUES (144, 72, 5, '蓝月亮洗衣液', 'P0005', '3kg*4瓶', 'BOX', 100.00, '', '2026-06-15 14:12:12', '2026-06-15 14:12:12', 0, 85.00);
INSERT INTO `purchase_request_item` VALUES (145, 73, 6, '维达纸巾', 'P0006', '3层*10包', 'BOX', 200.00, '', '2026-06-15 14:13:09', '2026-06-15 14:13:09', 0, 32.00);
INSERT INTO `purchase_request_item` VALUES (146, 73, 7, '金龙鱼调和油', 'P0007', '5L*4桶', 'BOX', 100.00, '', '2026-06-15 14:13:09', '2026-06-15 14:13:09', 0, 180.00);
INSERT INTO `purchase_request_item` VALUES (147, 74, 1, '农夫山泉矿泉水', 'P0001', '550ml*24瓶', 'BOX', 200.00, '', '2026-06-15 14:16:11', '2026-06-15 14:16:11', 0, 18.00);
INSERT INTO `purchase_request_item` VALUES (148, 74, 2, '可口可乐', 'P0002', '330ml*24罐', 'BOX', 50.00, '', '2026-06-15 14:16:11', '2026-06-15 14:16:11', 0, 45.00);
INSERT INTO `purchase_request_item` VALUES (149, 74, 3, '乐事薯片原味', 'P0003', '75g*12包', 'BOX', 100.00, '', '2026-06-15 14:16:11', '2026-06-15 14:16:11', 0, 38.00);
INSERT INTO `purchase_request_item` VALUES (150, 74, 4, '奥利奥饼干', 'P0004', '388g*12盒', 'BOX', 300.00, '', '2026-06-15 14:16:11', '2026-06-15 14:16:11', 0, 58.00);
INSERT INTO `purchase_request_item` VALUES (151, 74, 5, '蓝月亮洗衣液', 'P0005', '3kg*4瓶', 'BOX', 200.00, '', '2026-06-15 14:16:11', '2026-06-15 14:16:11', 0, 85.00);

-- ----------------------------
-- Table structure for purchase_request_review_log
-- ----------------------------
DROP TABLE IF EXISTS `purchase_request_review_log`;
CREATE TABLE `purchase_request_review_log`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '日志ID',
  `request_id` bigint NOT NULL COMMENT '要货单ID',
  `reviewer_id` bigint NOT NULL COMMENT '审核人ID',
  `reviewer_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '审核人姓名',
  `review_result` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '审核结果: 0-通过 1-驳回',
  `reject_reason` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '驳回原因',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '审核备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_request`(`request_id` ASC) USING BTREE,
  INDEX `idx_reviewer`(`reviewer_id` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 64 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '要货审核日志表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of purchase_request_review_log
-- ----------------------------
INSERT INTO `purchase_request_review_log` VALUES (60, 71, 1, '超级管理员', '0', NULL, '', '2026-06-15 14:17:38', '2026-06-15 14:17:38', 0);
INSERT INTO `purchase_request_review_log` VALUES (61, 72, 1, '超级管理员', '1', '暂不采购该货品，该货品下架', '', '2026-06-15 14:18:31', '2026-06-15 14:18:31', 0);
INSERT INTO `purchase_request_review_log` VALUES (62, 73, 1, '超级管理员', '0', NULL, '', '2026-06-15 14:18:36', '2026-06-15 14:18:36', 0);
INSERT INTO `purchase_request_review_log` VALUES (63, 74, 1, '超级管理员', '0', NULL, '', '2026-06-15 14:18:39', '2026-06-15 14:18:39', 0);

-- ----------------------------
-- Table structure for quote
-- ----------------------------
DROP TABLE IF EXISTS `quote`;
CREATE TABLE `quote`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '报价ID',
  `inquiry_id` bigint NOT NULL COMMENT '询价单ID',
  `supplier_id` bigint NOT NULL COMMENT '供应商ID',
  `supplier_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '供应商名称',
  `total_amount` decimal(12, 2) NULL DEFAULT NULL COMMENT '报价总金额',
  `supply_cycle` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '供货周期',
  `delivery_mode` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '配送方式',
  `after_sale_desc` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '售后说明',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '报价状态',
  `quote_submit_time` datetime NULL DEFAULT NULL COMMENT '报价提交时间（供应商完成报价并提交的时间）',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_quote_inquiry_supplier`(`inquiry_id` ASC, `supplier_id` ASC, (IF(`deleted` = 0, 0, NULL))) USING BTREE,
  INDEX `idx_inquiry`(`inquiry_id` ASC) USING BTREE,
  INDEX `idx_supplier`(`supplier_id` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 115 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '报价单表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of quote
-- ----------------------------
INSERT INTO `quote` VALUES (109, 69, 1, '北京鑫源食品有限公司', 80000.00, 'T+2', 'LOGISTICS', '保证产品质量', '3', '2026-06-15 14:38:57', '2026-06-15 14:33:59', '2026-06-15 14:38:56', 0);
INSERT INTO `quote` VALUES (110, 69, 4, '深圳佳美生鲜有限公司', NULL, NULL, NULL, NULL, '4', NULL, '2026-06-15 14:33:59', '2026-06-15 15:23:01', 0);
INSERT INTO `quote` VALUES (111, 70, 1, '北京鑫源食品有限公司', 150000.00, 'T+2', 'LOGISTICS', '保证产品品质', '3', '2026-06-15 14:39:40', '2026-06-15 14:34:36', '2026-06-15 14:39:39', 0);
INSERT INTO `quote` VALUES (112, 70, 5, '杭州旺旺零食有限公司', 90000.00, 'T+2', 'EXPRESS', '保证产品品质', '3', '2026-06-15 15:06:28', '2026-06-15 14:34:36', '2026-06-15 15:06:28', 0);
INSERT INTO `quote` VALUES (113, 71, 2, '上海恒通日用品有限公司', 140000.00, 'T+2', 'DOOR_TO_DOOR', '保证产品品质', '3', '2026-06-15 14:41:17', '2026-06-15 14:35:02', '2026-06-15 14:41:17', 0);
INSERT INTO `quote` VALUES (114, 71, 3, '广州华南粮油有限公司', 25000.00, 'T+2', 'LOGISTICS', '保证产品品质', '3', '2026-06-15 14:42:32', '2026-06-15 14:35:02', '2026-06-15 14:42:31', 0);

-- ----------------------------
-- Table structure for quote_item
-- ----------------------------
DROP TABLE IF EXISTS `quote_item`;
CREATE TABLE `quote_item`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '报价明细ID',
  `quote_id` bigint NOT NULL COMMENT '报价单ID',
  `inquiry_item_id` bigint NULL DEFAULT NULL COMMENT '询价单明细ID',
  `product_id` bigint NOT NULL COMMENT '商品ID',
  `product_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '商品名称',
  `product_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '商品编码',
  `specification` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '规格',
  `unit` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '单位',
  `unit_price` decimal(10, 2) NULL DEFAULT NULL COMMENT '报价单价',
  `quantity` decimal(10, 2) NULL DEFAULT NULL COMMENT '报价数量',
  `subtotal` decimal(12, 2) NULL DEFAULT NULL COMMENT '报价小计',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '备注',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '报价状态: 0-待评标 1-已中标 2-未中标',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  `purchase_quantity` decimal(10, 2) NULL DEFAULT NULL COMMENT '实际采购数量',
  `store_allocations` text CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL COMMENT '门店分配JSON格式: [{\"storeId\":1,\"storeName\":\"门店A\",\"quantity\":30},{\"storeId\":2,\"storeName\":\"门店B\",\"quantity\":50}]',
  `max_supply_quantity` decimal(10, 2) NULL DEFAULT NULL COMMENT '最大供货数量（供应商填写的最大可供应数量）',
  `product_image` varchar(2048) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '商品图片 ID 列表，JSON格式',
  `product_video` varchar(2048) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '商品视频 ID 列表，JSON格式',
  `warranty` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '质保方案',
  `purchase_price` decimal(10, 2) NULL DEFAULT NULL COMMENT '采购单价（中标后总部核定）',
  `actual_supply_quantity` decimal(10, 2) NULL DEFAULT NULL COMMENT '实际供货数量',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_quote_inquiry_item`(`quote_id` ASC, `inquiry_item_id` ASC, (IF(`deleted` = 0, 0, NULL))) USING BTREE,
  INDEX `idx_quote`(`quote_id` ASC) USING BTREE,
  INDEX `idx_product`(`product_id` ASC) USING BTREE,
  INDEX `idx_status`(`status` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 208 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '报价明细表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of quote_item
-- ----------------------------
INSERT INTO `quote_item` VALUES (191, 109, 123, 1, '农夫山泉矿泉水', 'P0001', '550ml*24瓶', 'BOX', NULL, 300.00, NULL, NULL, '0', '2026-06-15 14:33:59', '2026-06-15 14:38:56', 1, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL);
INSERT INTO `quote_item` VALUES (192, 110, 123, 1, '农夫山泉矿泉水', 'P0001', '550ml*24瓶', 'BOX', NULL, 300.00, NULL, NULL, '4', '2026-06-15 14:33:59', '2026-06-15 15:23:01', 0, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL);
INSERT INTO `quote_item` VALUES (193, 109, 124, 2, '可口可乐', 'P0002', '330ml*24罐', 'BOX', NULL, 100.00, NULL, NULL, '0', '2026-06-15 14:33:59', '2026-06-15 14:38:56', 1, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL);
INSERT INTO `quote_item` VALUES (194, 111, 125, 3, '乐事薯片原味', 'P0003', '75g*12包', 'BOX', NULL, 300.00, NULL, NULL, '0', '2026-06-15 14:34:36', '2026-06-15 14:39:39', 1, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL);
INSERT INTO `quote_item` VALUES (195, 112, 125, 3, '乐事薯片原味', 'P0003', '75g*12包', 'BOX', NULL, 300.00, NULL, NULL, '0', '2026-06-15 14:34:36', '2026-06-15 15:06:28', 1, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL);
INSERT INTO `quote_item` VALUES (196, 111, 126, 4, '奥利奥饼干', 'P0004', '388g*12盒', 'BOX', NULL, 300.00, NULL, NULL, '0', '2026-06-15 14:34:36', '2026-06-15 14:39:39', 1, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL);
INSERT INTO `quote_item` VALUES (197, 113, 127, 5, '蓝月亮洗衣液', 'P0005', '3kg*4瓶', 'BOX', NULL, 200.00, NULL, NULL, '0', '2026-06-15 14:35:02', '2026-06-15 14:41:17', 1, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL);
INSERT INTO `quote_item` VALUES (198, 113, 128, 6, '维达纸巾', 'P0006', '3层*10包', 'BOX', NULL, 200.00, NULL, NULL, '0', '2026-06-15 14:35:02', '2026-06-15 14:41:17', 1, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL);
INSERT INTO `quote_item` VALUES (199, 114, 129, 7, '金龙鱼调和油', 'P0007', '5L*4桶', 'BOX', NULL, 100.00, NULL, NULL, '0', '2026-06-15 14:35:02', '2026-06-15 14:42:31', 1, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL);
INSERT INTO `quote_item` VALUES (200, 109, 123, 1, '农夫山泉矿泉水', 'P0001', '550ml*24瓶', 'BOX', 200.00, 300.00, 60000.00, '', '3', '2026-06-15 14:38:56', '2026-06-15 15:22:50', 0, 100.00, '[{\"storeId\":1,\"storeName\":\"北京朝阳门店\",\"demandQuantity\":100,\"quantity\":34},{\"storeId\":2,\"storeName\":\"北京海淀门店\",\"demandQuantity\":200,\"quantity\":66}]', 100.00, '', '', 'DAYS_7', NULL, NULL);
INSERT INTO `quote_item` VALUES (201, 109, 124, 2, '可口可乐', 'P0002', '330ml*24罐', 'BOX', 200.00, 100.00, 20000.00, '', '3', '2026-06-15 14:38:56', '2026-06-15 15:22:47', 0, 100.00, '[{\"storeId\":1,\"storeName\":\"北京朝阳门店\",\"demandQuantity\":50,\"quantity\":50},{\"storeId\":2,\"storeName\":\"北京海淀门店\",\"demandQuantity\":50,\"quantity\":50}]', 500.00, '', '', 'NONE', NULL, NULL);
INSERT INTO `quote_item` VALUES (202, 111, 125, 3, '乐事薯片原味', 'P0003', '75g*12包', 'BOX', 250.00, 300.00, 75000.00, '', '3', '2026-06-15 14:39:39', '2026-06-15 15:17:40', 0, 200.00, '[{\"storeId\":1,\"storeName\":\"北京朝阳门店\",\"demandQuantity\":200,\"quantity\":100},{\"storeId\":2,\"storeName\":\"北京海淀门店\",\"demandQuantity\":100,\"quantity\":100}]', 500.00, '', '', 'DAYS_7', NULL, NULL);
INSERT INTO `quote_item` VALUES (203, 111, 126, 4, '奥利奥饼干', 'P0004', '388g*12盒', 'BOX', 250.00, 300.00, 75000.00, '', '3', '2026-06-15 14:39:39', '2026-06-15 15:19:04', 0, 200.00, '[{\"storeId\":2,\"storeName\":\"北京海淀门店\",\"demandQuantity\":300,\"quantity\":200}]', 200.00, '', '', 'NONE', NULL, NULL);
INSERT INTO `quote_item` VALUES (204, 113, 127, 5, '蓝月亮洗衣液', 'P0005', '3kg*4瓶', 'BOX', 500.00, 200.00, 100000.00, '', '3', '2026-06-15 14:41:17', '2026-06-15 14:57:16', 0, 200.00, '[{\"storeId\":2,\"storeName\":\"北京海淀门店\",\"demandQuantity\":200,\"quantity\":200}]', 500.00, '', '', 'DAYS_30', NULL, NULL);
INSERT INTO `quote_item` VALUES (205, 113, 128, 6, '维达纸巾', 'P0006', '3层*10包', 'BOX', 200.00, 200.00, 40000.00, '', '3', '2026-06-15 14:41:17', '2026-06-15 14:57:28', 0, 200.00, '[{\"storeId\":1,\"storeName\":\"北京朝阳门店\",\"demandQuantity\":200,\"quantity\":200}]', 500.00, '', '', 'DAYS_15', NULL, NULL);
INSERT INTO `quote_item` VALUES (206, 114, 129, 7, '金龙鱼调和油', 'P0007', '5L*4桶', 'BOX', 250.00, 100.00, 25000.00, '', '3', '2026-06-15 14:42:31', '2026-06-15 14:57:37', 0, 100.00, '[{\"storeId\":1,\"storeName\":\"北京朝阳门店\",\"demandQuantity\":100,\"quantity\":100}]', 500.00, '', '', 'DAYS_15', NULL, NULL);
INSERT INTO `quote_item` VALUES (207, 112, 125, 3, '乐事薯片原味', 'P0003', '75g*12包', 'BOX', 300.00, 300.00, 90000.00, '', '3', '2026-06-15 15:06:28', '2026-06-15 15:18:10', 0, 100.00, '[{\"storeId\":1,\"storeName\":\"北京朝阳门店\",\"demandQuantity\":200,\"quantity\":100},{\"storeId\":2,\"storeName\":\"北京海淀门店\",\"demandQuantity\":100,\"quantity\":0}]', 500.00, '', '', 'NONE', NULL, NULL);

-- ----------------------------
-- Table structure for receiving_item
-- ----------------------------
DROP TABLE IF EXISTS `receiving_item`;
CREATE TABLE `receiving_item`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '收货明细ID',
  `receiving_id` bigint NOT NULL COMMENT '收货记录ID',
  `order_item_id` bigint NULL DEFAULT NULL COMMENT '采购单明细ID',
  `product_id` bigint NOT NULL COMMENT '商品ID',
  `product_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '商品名称',
  `product_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '商品编码',
  `specification` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '规格',
  `unit` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '单位',
  `ordered_quantity` decimal(10, 2) NULL DEFAULT NULL COMMENT '约定数量',
  `actual_quantity` decimal(10, 2) NULL DEFAULT NULL COMMENT '实际到货数量',
  `damaged_quantity` decimal(10, 2) NULL DEFAULT 0.00 COMMENT '破损数量',
  `shortage_quantity` decimal(10, 2) NULL DEFAULT 0.00 COMMENT '缺货数量',
  `result` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '验收结果: 0-正常 1-异常',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_receiving`(`receiving_id` ASC) USING BTREE,
  INDEX `idx_product`(`product_id` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 41 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '收货明细表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of receiving_item
-- ----------------------------
INSERT INTO `receiving_item` VALUES (36, 30, 92, 3, '乐事薯片原味', 'P0003', '75g*12包', 'BOX', 0.00, 0.00, 0.00, 0.00, '0', NULL, '2026-06-15 15:44:19', '2026-06-15 15:44:19', 0);
INSERT INTO `receiving_item` VALUES (37, 31, 85, 5, '蓝月亮洗衣液', 'P0005', '3kg*4瓶', 'BOX', 200.00, 200.00, 0.00, 0.00, '0', NULL, '2026-06-15 15:44:24', '2026-06-15 15:44:24', 0);
INSERT INTO `receiving_item` VALUES (38, 32, 88, 3, '乐事薯片原味', 'P0003', '75g*12包', 'BOX', 100.00, 100.00, 0.00, 0.00, '0', NULL, '2026-06-15 15:45:43', '2026-06-15 15:45:43', 0);
INSERT INTO `receiving_item` VALUES (39, 33, 91, 3, '乐事薯片原味', 'P0003', '75g*12包', 'BOX', 100.00, 100.00, 0.00, 0.00, '0', NULL, '2026-06-15 15:45:45', '2026-06-15 15:45:45', 0);
INSERT INTO `receiving_item` VALUES (40, 34, 86, 6, '维达纸巾', 'P0006', '3层*10包', 'BOX', 200.00, 200.00, 0.00, 0.00, '0', NULL, '2026-06-15 15:45:49', '2026-06-15 15:45:49', 0);

-- ----------------------------
-- Table structure for receiving_record
-- ----------------------------
DROP TABLE IF EXISTS `receiving_record`;
CREATE TABLE `receiving_record`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '收货记录ID',
  `order_id` bigint NOT NULL COMMENT '采购单ID',
  `store_id` bigint NOT NULL COMMENT '门店ID',
  `store_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '门店名称',
  `receiving_time` datetime NULL DEFAULT NULL COMMENT '收货时间',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '收货状态: 0-待收货 1-已收货 2-部分收货 3-异常',
  `pre_abnormal_status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '异常前收货状态',
  `abnormal_placeholder` tinyint NOT NULL DEFAULT 0 COMMENT '异常临时占位记录',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '验收备注',
  `operator_id` bigint NULL DEFAULT NULL COMMENT '操作人ID',
  `operator_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '操作人名称',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_order_store`(`order_id` ASC, `store_id` ASC, (IF(`deleted` = 0, 0, NULL))) USING BTREE,
  INDEX `idx_order`(`order_id` ASC) USING BTREE,
  INDEX `idx_store`(`store_id` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 35 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '收货记录表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of receiving_record
-- ----------------------------
INSERT INTO `receiving_record` VALUES (27, 40, 1, '北京鑫源食品有限公司', '2026-06-15 15:38:36', '3', NULL, 0, '[管理员标记] 商品存在质量问题', 0, '系统', '2026-06-15 15:38:36', '2026-06-15 15:38:36', 0);
INSERT INTO `receiving_record` VALUES (28, 40, 2, '北京鑫源食品有限公司', '2026-06-15 15:38:36', '3', NULL, 0, '[管理员标记] 商品存在质量问题', 0, '系统', '2026-06-15 15:38:36', '2026-06-15 15:38:36', 0);
INSERT INTO `receiving_record` VALUES (29, 38, 2, '北京鑫源食品有限公司', '2026-06-15 15:44:01', '3', NULL, 0, '存在商品质量问题', 2, '李四', '2026-06-15 15:44:00', '2026-06-15 15:44:00', 0);
INSERT INTO `receiving_record` VALUES (30, 39, 2, '杭州旺旺零食有限公司', '2026-06-15 15:44:20', '1', NULL, 0, '', 2, '李四', '2026-06-15 15:44:19', '2026-06-15 15:44:19', 0);
INSERT INTO `receiving_record` VALUES (31, 36, 2, '上海恒通日用品有限公司', '2026-06-15 15:44:24', '1', NULL, 0, '', 2, '李四', '2026-06-15 15:44:24', '2026-06-15 15:44:24', 0);
INSERT INTO `receiving_record` VALUES (32, 38, 1, '北京鑫源食品有限公司', '2026-06-15 15:45:43', '1', NULL, 0, '', 1, '张三', '2026-06-15 15:45:43', '2026-06-15 15:45:43', 0);
INSERT INTO `receiving_record` VALUES (33, 39, 1, '杭州旺旺零食有限公司', '2026-06-15 15:45:46', '1', NULL, 0, '', 1, '张三', '2026-06-15 15:45:45', '2026-06-15 15:45:45', 0);
INSERT INTO `receiving_record` VALUES (34, 36, 1, '上海恒通日用品有限公司', '2026-06-15 15:45:50', '1', NULL, 0, '', 1, '张三', '2026-06-15 15:45:49', '2026-06-15 15:45:49', 0);

-- ----------------------------
-- Table structure for store
-- ----------------------------
DROP TABLE IF EXISTS `store`;
CREATE TABLE `store`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '门店ID',
  `store_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '门店编码',
  `store_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '门店名称',
  `address` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '门店地址',
  `region` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '所在区域',
  `level` varchar(10) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT 'C' COMMENT '门店等级: A/B/C',
  `contact_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '联系人',
  `contact_phone` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '联系电话',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '门店状态: 0-启用 1-禁用',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_store_code`(`store_code` ASC, (IF(`deleted` = 0, 0, NULL))) USING BTREE,
  INDEX `idx_status`(`status` ASC) USING BTREE,
  INDEX `idx_region`(`region` ASC) USING BTREE,
  INDEX `idx_level`(`level` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 7 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '门店表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of store
-- ----------------------------
INSERT INTO `store` VALUES (1, 'ST001', '北京朝阳门店', '北京市朝阳区建国路88号', '0', 'A', '张三', '13800138001', '0', '北京核心商圈旗舰店', '2026-01-15 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `store` VALUES (2, 'ST002', '北京海淀门店', '北京市海淀区中关村大街1号', '0', 'A', '李四', '13800138002', '0', '科技园区店', '2026-02-20 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `store` VALUES (3, 'ST003', '上海浦东门店', '上海市浦东新区陆家嘴环路1000号', '2', 'A', '王五', '13800138003', '0', '金融中心店', '2026-03-10 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `store` VALUES (4, 'ST004', '广州天河门店', '广州市天河区天河路383号', '4', 'B', '赵六', '13800138004', '0', '商业中心店', '2026-04-05 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `store` VALUES (5, 'ST005', '深圳南山门店', '深圳市南山区科技园南路1号', '4', 'B', '孙七', '13800138005', '0', '科技园店', '2026-05-15 10:00:00', '2026-06-01 10:00:00', 0);

-- ----------------------------
-- Table structure for store_account
-- ----------------------------
DROP TABLE IF EXISTS `store_account`;
CREATE TABLE `store_account`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '账号ID',
  `store_id` bigint NOT NULL COMMENT '关联门店ID',
  `account` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '登录账号',
  `password` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '登录密码',
  `contact_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '联系人姓名',
  `contact_phone` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '联系电话',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '账号状态: 0-启用 1-禁用',
  `notification_enabled` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '1' COMMENT '消息通知: 0-关闭 1-开启',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_account`(`account` ASC, (IF(`deleted` = 0, 0, NULL))) USING BTREE,
  INDEX `idx_store`(`store_id` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 6 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '门店账号表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of store_account
-- ----------------------------
INSERT INTO `store_account` VALUES (1, 1, 'store_bj_cy', '$2a$10$Bp1L2.m8qSsnmIywb5jDZuaQPJDHX.sKZg6IpN84dzRtktVOsc5Zi', '张三', '13800138001', '0', '0', '北京朝阳门店管理员', '2026-01-15 10:00:00', '2026-06-15 18:11:16', 0);
INSERT INTO `store_account` VALUES (2, 2, 'store_bj_hd', '$2a$10$Bp1L2.m8qSsnmIywb5jDZuaQPJDHX.sKZg6IpN84dzRtktVOsc5Zi', '李四', '13800138002', '0', '1', '北京海淀门店管理员', '2026-02-20 10:00:00', '2026-06-10 18:13:20', 0);
INSERT INTO `store_account` VALUES (3, 3, 'store_sh_pd', '$2a$10$Bp1L2.m8qSsnmIywb5jDZuaQPJDHX.sKZg6IpN84dzRtktVOsc5Zi', '王五', '13800138003', '0', '1', '上海浦东门店管理员', '2026-03-10 10:00:00', '2026-06-10 18:13:22', 0);
INSERT INTO `store_account` VALUES (4, 4, 'store_gz_th', '$2a$10$Bp1L2.m8qSsnmIywb5jDZuaQPJDHX.sKZg6IpN84dzRtktVOsc5Zi', '赵六', '13800138004', '0', '1', '广州天河门店管理员', '2026-04-05 10:00:00', '2026-06-10 18:13:25', 0);
INSERT INTO `store_account` VALUES (5, 5, 'store_sz_ns', '$2a$10$Bp1L2.m8qSsnmIywb5jDZuaQPJDHX.sKZg6IpN84dzRtktVOsc5Zi', '孙七', '13800138005', '0', '1', '深圳南山门店管理员', '2026-05-15 10:00:00', '2026-06-10 18:13:28', 0);

-- ----------------------------
-- Table structure for supplier
-- ----------------------------
DROP TABLE IF EXISTS `supplier`;
CREATE TABLE `supplier`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '供应商ID',
  `supplier_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '供应商编码',
  `supplier_name` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '供应商名称',
  `short_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '供应商简称',
  `contact_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '联系人',
  `contact_phone` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '联系电话',
  `address` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '联系地址',
  `level` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '供应商等级',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '状态: 0-启用 1-禁用',
  `audit_status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '入驻审核状态: 0-待审核 1-通过 2-驳回',
  `quote_count` int NULL DEFAULT 0 COMMENT '报价次数',
  `win_count` int NULL DEFAULT 0 COMMENT '中标次数',
  `win_rate` decimal(5, 2) NULL DEFAULT 0.00 COMMENT '中标率(%)',
  `performance_score` decimal(3, 1) NULL DEFAULT 0.0 COMMENT '履约评分',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_supplier_code`(`supplier_code` ASC) USING BTREE,
  INDEX `idx_status`(`status` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 9 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '供应商表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of supplier
-- ----------------------------
INSERT INTO `supplier` VALUES (1, 'SUP001', '北京鑫源食品有限公司', '鑫源食品', '刘强', '13900139001', '北京市丰台区新发地批发市场', 'A', '0', '1', 2, 2, 100.00, 0.0, '主营休闲食品、饮料', '2026-01-10 10:00:00', '2026-06-15 15:38:36', 0);
INSERT INTO `supplier` VALUES (2, 'SUP002', '上海恒通日用品有限公司', '恒通日用', '陈刚', '13900139002', '上海市闵行区七宝工业园区', 'A', '0', '1', 1, 1, 100.00, 5.0, '主营日用品、清洁用品', '2026-01-15 10:00:00', '2026-06-15 15:45:49', 0);
INSERT INTO `supplier` VALUES (3, 'SUP003', '广州华南粮油有限公司', '华南粮油', '李明', '13900139003', '广州市白云区粮油批发市场', 'B', '0', '1', 1, 1, 100.00, 2.5, '主营粮油、调味品', '2026-02-01 10:00:00', '2026-06-15 14:57:37', 0);
INSERT INTO `supplier` VALUES (4, 'SUP004', '深圳佳美生鲜有限公司', '佳美生鲜', '周芳', '13900139004', '深圳市宝安区农产品批发市场', 'A', '0', '1', 0, 0, 0.00, 2.5, '主营生鲜、水果', '2026-02-20 10:00:00', '2026-06-15 15:23:01', 0);
INSERT INTO `supplier` VALUES (5, 'SUP005', '杭州旺旺零食有限公司', '旺旺零食', '吴涛', '13900139005', '杭州市萧山区经济开发区', 'B', '0', '1', 1, 1, 100.00, 5.0, '主营零食、糖果', '2026-03-01 10:00:00', '2026-06-15 15:45:45', 0);

-- ----------------------------
-- Table structure for supplier_account
-- ----------------------------
DROP TABLE IF EXISTS `supplier_account`;
CREATE TABLE `supplier_account`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '账号ID',
  `supplier_id` bigint NOT NULL COMMENT '关联供应商ID',
  `account` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '登录账号',
  `password` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '登录密码',
  `contact_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '联系人姓名',
  `contact_phone` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '联系电话',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '账号状态: 0-启用 1-禁用',
  `notification_enabled` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '1' COMMENT '消息通知: 0-关闭 1-开启',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_account`(`account` ASC, (IF(`deleted` = 0, 0, NULL))) USING BTREE,
  INDEX `idx_supplier`(`supplier_id` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 6 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '供应商账号表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of supplier_account
-- ----------------------------
INSERT INTO `supplier_account` VALUES (1, 1, 'supp_xinyuan', '$2a$10$Bp1L2.m8qSsnmIywb5jDZuaQPJDHX.sKZg6IpN84dzRtktVOsc5Zi', '刘强', '13900139001', '0', '0', '北京鑫源食品', '2026-01-10 10:00:00', '2026-06-12 11:24:12', 0);
INSERT INTO `supplier_account` VALUES (2, 2, 'supp_hengtong', '$2a$10$Bp1L2.m8qSsnmIywb5jDZuaQPJDHX.sKZg6IpN84dzRtktVOsc5Zi', '陈刚', '13900139002', '0', '1', '上海恒通日用', '2026-01-15 10:00:00', '2026-06-10 18:12:45', 0);
INSERT INTO `supplier_account` VALUES (3, 3, 'supp_huanan', '$2a$10$Bp1L2.m8qSsnmIywb5jDZuaQPJDHX.sKZg6IpN84dzRtktVOsc5Zi', '李明', '13900139003', '0', '1', '广州华南粮油', '2026-02-01 10:00:00', '2026-06-10 18:12:48', 0);
INSERT INTO `supplier_account` VALUES (4, 4, 'supp_jiamei', '$2a$10$Bp1L2.m8qSsnmIywb5jDZuaQPJDHX.sKZg6IpN84dzRtktVOsc5Zi', '周芳', '13900139004', '0', '1', '深圳佳美生鲜', '2026-02-20 10:00:00', '2026-06-10 18:12:50', 0);
INSERT INTO `supplier_account` VALUES (5, 5, 'supp_wangwang', '$2a$10$Bp1L2.m8qSsnmIywb5jDZuaQPJDHX.sKZg6IpN84dzRtktVOsc5Zi', '吴涛', '13900139005', '0', '1', '杭州旺旺零食', '2026-03-01 10:00:00', '2026-06-10 18:12:54', 0);

-- ----------------------------
-- Table structure for sys_config
-- ----------------------------
DROP TABLE IF EXISTS `sys_config`;
CREATE TABLE `sys_config`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '参数ID',
  `config_key` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '参数键',
  `config_value` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '参数值',
  `config_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '参数名称',
  `config_group` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT 'default' COMMENT '参数分组',
  `is_system` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '是否系统内置: 0-否 1-是',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '备注',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '状态: 0-启用 1-禁用',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_config_key`(`config_key` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 6 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '系统参数配置表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of sys_config
-- ----------------------------
INSERT INTO `sys_config` VALUES (1, 'SYSTEM_NAME', '供应链协同采购平台', '系统名称', 'STRING', '0', '系统显示名称', '0', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `sys_config` VALUES (2, 'SYSTEM_VERSION', '1.0.0', '系统版本', 'STRING', '0', '当前系统版本号', '0', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `sys_config` VALUES (3, 'INQUIRY_EXPIRE_DAYS', '3', '询价单有效期(天)', 'NUMBER', '0', '询价单报价截止天数', '0', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `sys_config` VALUES (4, 'DELIVERY_DAYS', '7', '默认配送周期(天)', 'NUMBER', '0', '采购单默认配送天数', '0', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);
INSERT INTO `sys_config` VALUES (5, 'AUTO_CLOSE_ORDER_DAYS', '30', '自动关闭订单天数', 'NUMBER', '0', '超过此天数未处理的订单自动关闭', '0', '2026-06-01 10:00:00', '2026-06-01 10:00:00', 0);

-- ----------------------------
-- Table structure for sys_dict_category
-- ----------------------------
DROP TABLE IF EXISTS `sys_dict_category`;
CREATE TABLE `sys_dict_category`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '分类ID',
  `category_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '分类编码',
  `category_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '分类名称',
  `description` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '分类描述',
  `sort_order` int NULL DEFAULT 0 COMMENT '排序号',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '状态: 0-启用 1-禁用',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_category_code`(`category_code` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 35 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '字典分类表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of sys_dict_category
-- ----------------------------
INSERT INTO `sys_dict_category` VALUES (1, 'product_unit', '商品单位', '商品计量单位', 6, '0', '2026-05-30 18:52:17', '2026-06-05 08:17:04', 0);
INSERT INTO `sys_dict_category` VALUES (7, 'purchase_request_status', '要货单状态', '要货单审核状态', 8, '0', '2026-06-05 08:17:59', '2026-06-06 11:56:36', 0);
INSERT INTO `sys_dict_category` VALUES (8, 'inquiry_status', '询价单状态', '询价单状态', 2, '0', '2026-06-05 08:17:59', '2026-06-05 08:17:59', 0);
INSERT INTO `sys_dict_category` VALUES (9, 'quote_status', '报价状态', '报价单状态', 3, '0', '2026-06-05 08:17:59', '2026-06-05 08:17:59', 0);
INSERT INTO `sys_dict_category` VALUES (10, 'purchase_order_status', '采购单状态', '采购单状态', 4, '0', '2026-06-05 08:17:59', '2026-06-05 08:17:59', 0);
INSERT INTO `sys_dict_category` VALUES (11, 'supplier_status', '供应商状态', '供应商状态', 5, '0', '2026-06-05 08:17:59', '2026-06-05 08:17:59', 0);
INSERT INTO `sys_dict_category` VALUES (12, 'audit_status', '审核状态', '审核状态', 6, '0', '2026-06-05 08:17:59', '2026-06-05 08:17:59', 0);
INSERT INTO `sys_dict_category` VALUES (13, 'common_status', '通用状态', '通用状态', 7, '0', '2026-06-05 08:17:59', '2026-06-05 16:33:14', 0);
INSERT INTO `sys_dict_category` VALUES (14, 'demand_aggregate_status', '需求汇总状态', '需求汇总状态', 1, '0', '2026-06-05 08:17:59', '2026-06-06 11:56:27', 0);
INSERT INTO `sys_dict_category` VALUES (15, 'aggregated_status', '汇总状态', '是否已汇总', 9, '0', '2026-06-05 08:17:59', '2026-06-05 08:17:59', 0);
INSERT INTO `sys_dict_category` VALUES (16, 'supply_cycle', '供货周期', '供应商报价时的供货周期选项', 10, '0', '2026-06-05 10:35:47', '2026-06-05 10:35:47', 0);
INSERT INTO `sys_dict_category` VALUES (17, 'delivery_mode', '配送方式', '供应商报价时的配送方式选项', 11, '0', '2026-06-05 10:35:47', '2026-06-05 10:35:47', 0);
INSERT INTO `sys_dict_category` VALUES (18, 'warranty_plan', '质保方案', '供应商报价时的质保方案选项', 12, '0', '2026-06-05 10:35:47', '2026-06-05 10:35:47', 0);
INSERT INTO `sys_dict_category` VALUES (19, 'urgency_level', '要货紧急程度', '要货单的紧急程度分类', 13, '0', '2026-06-05 10:40:20', '2026-06-05 10:40:20', 0);
INSERT INTO `sys_dict_category` VALUES (20, 'file_storage_type', '文件存储类型', '文件存储平台的类型', 14, '0', '2026-06-05 10:44:01', '2026-06-05 10:44:01', 0);
INSERT INTO `sys_dict_category` VALUES (21, 'level', '等级', '等级', 11, '0', '2026-06-07 12:48:36', '2026-06-07 12:52:41', 0);
INSERT INTO `sys_dict_category` VALUES (22, 'supplier_type', '供应商类型', '类型:主供,备选', 0, '0', '2026-06-07 12:51:00', '2026-06-07 12:51:00', 0);
INSERT INTO `sys_dict_category` VALUES (23, 'notify_type', '通知类型', '', 0, '0', '2026-06-07 12:55:31', '2026-06-07 12:55:31', 0);
INSERT INTO `sys_dict_category` VALUES (24, 'abnormal_status', '异常状态', '', 0, '0', '2026-06-07 13:01:25', '2026-06-07 13:01:25', 0);
INSERT INTO `sys_dict_category` VALUES (25, 'handle_method', '处理方式', '', 0, '0', '2026-06-07 13:04:10', '2026-06-07 13:04:10', 0);
INSERT INTO `sys_dict_category` VALUES (26, 'abnormal_type', '异常类型', '', 0, '0', '2026-06-07 13:06:02', '2026-06-07 13:06:02', 0);
INSERT INTO `sys_dict_category` VALUES (27, 'fulfillment_stage', '履约阶段', '', 0, '0', '2026-06-07 13:10:42', '2026-06-07 13:10:42', 0);
INSERT INTO `sys_dict_category` VALUES (28, 'inquiry_mode', '询价方式', '', 0, '0', '2026-06-07 16:55:28', '2026-06-07 16:55:28', 0);
INSERT INTO `sys_dict_category` VALUES (29, 'read_status', '阅读状态', '', 0, '0', '2026-06-07 17:15:29', '2026-06-07 17:15:29', 0);
INSERT INTO `sys_dict_category` VALUES (30, 'receiver_type', '接收类型', '', 0, '0', '2026-06-07 17:18:54', '2026-06-07 17:18:54', 0);
INSERT INTO `sys_dict_category` VALUES (31, 'region', '区域', '', 0, '0', '2026-06-07 18:24:02', '2026-06-07 18:24:02', 0);
INSERT INTO `sys_dict_category` VALUES (32, 'config_group', '配置分组', '', 0, '0', '2026-06-07 18:47:36', '2026-06-07 18:47:36', 0);
INSERT INTO `sys_dict_category` VALUES (33, 'config_notice_type', '通知类型', '', 0, '0', '2026-06-07 19:01:03', '2026-06-07 19:01:03', 0);
INSERT INTO `sys_dict_category` VALUES (34, 'picking_status', '配货状态', '', 0, '0', '2026-06-11 18:09:01', '2026-06-11 18:09:01', 0);

-- ----------------------------
-- Table structure for sys_dict_item
-- ----------------------------
DROP TABLE IF EXISTS `sys_dict_item`;
CREATE TABLE `sys_dict_item`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '字典项ID',
  `category_id` bigint NOT NULL COMMENT '所属字典分类ID',
  `item_label` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '字典项标签',
  `item_value` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '字典项值',
  `item_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '字典项编码',
  `sort_order` int NULL DEFAULT 0 COMMENT '排序号',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '状态: 0-启用 1-禁用',
  `remark` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '备注说明',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_category`(`category_id` ASC) USING BTREE,
  INDEX `idx_status`(`status` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 136 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '字典项表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of sys_dict_item
-- ----------------------------
INSERT INTO `sys_dict_item` VALUES (1, 1, '箱', 'BOX', 'BOX', 1, '0', NULL, '2026-05-30 18:52:27', '2026-06-06 15:51:21', 0);
INSERT INTO `sys_dict_item` VALUES (2, 1, '袋', 'BAG', 'BAG', 2, '0', NULL, '2026-05-30 18:52:27', '2026-06-06 15:51:17', 0);
INSERT INTO `sys_dict_item` VALUES (3, 1, '桶', 'BUCKET', 'BUCKET', 3, '0', NULL, '2026-05-30 18:52:27', '2026-06-06 15:51:14', 0);
INSERT INTO `sys_dict_item` VALUES (4, 1, '瓶', 'PIECE', 'BOTTLE', 4, '0', NULL, '2026-05-30 18:52:27', '2026-06-06 15:51:11', 0);
INSERT INTO `sys_dict_item` VALUES (5, 1, '个', 'PIECE', 'PIECE', 5, '0', NULL, '2026-05-30 18:52:27', '2026-06-06 15:51:09', 0);
INSERT INTO `sys_dict_item` VALUES (6, 1, '盘', 'TRAY', 'TRAY', 6, '0', NULL, '2026-05-30 18:52:27', '2026-06-06 15:51:06', 0);
INSERT INTO `sys_dict_item` VALUES (7, 1, '卷', 'ROLL', 'ROLL', 7, '0', NULL, '2026-05-30 18:52:27', '2026-06-06 15:51:04', 0);
INSERT INTO `sys_dict_item` VALUES (8, 1, 'kg', 'KG', 'KG', 8, '0', NULL, '2026-05-30 18:52:27', '2026-06-06 15:51:01', 0);
INSERT INTO `sys_dict_item` VALUES (9, 1, '件', 'PIECE', 'PIECE', 9, '0', NULL, '2026-05-30 18:52:27', '2026-06-06 15:50:59', 0);
INSERT INTO `sys_dict_item` VALUES (10, 1, '包', 'PACK', 'PACK', 10, '0', NULL, '2026-05-30 18:52:27', '2026-06-06 15:50:56', 0);
INSERT INTO `sys_dict_item` VALUES (12, 7, '待审核', '0', 'PENDING_AUDIT', 1, '0', '', '2026-06-05 08:17:59', '2026-06-06 11:56:20', 0);
INSERT INTO `sys_dict_item` VALUES (13, 7, '审核通过', '1', 'APPROVED', 2, '0', NULL, '2026-06-05 08:17:59', '2026-06-05 08:17:59', 0);
INSERT INTO `sys_dict_item` VALUES (14, 7, '审核驳回', '2', 'REJECTED', 3, '0', NULL, '2026-06-05 08:17:59', '2026-06-05 08:17:59', 0);
INSERT INTO `sys_dict_item` VALUES (136, 7, '已撤回', '3', 'WITHDRAWN', 4, '0', NULL, '2026-11-02 00:00:00', '2026-11-02 00:00:00', 0);
INSERT INTO `sys_dict_item` VALUES (15, 8, '待报价', '0', 'PENDING_QUOTE', 1, '0', NULL, '2026-06-05 08:17:59', '2026-06-05 08:17:59', 0);
INSERT INTO `sys_dict_item` VALUES (16, 8, '已报价', '1', 'QUOTED', 2, '0', NULL, '2026-06-05 08:17:59', '2026-06-05 08:17:59', 0);
INSERT INTO `sys_dict_item` VALUES (17, 8, '评标中', '2', 'EVALUATING', 3, '0', NULL, '2026-06-05 08:17:59', '2026-06-05 08:17:59', 0);
INSERT INTO `sys_dict_item` VALUES (18, 8, '已完成', '3', 'COMPLETED', 4, '0', NULL, '2026-06-05 08:17:59', '2026-06-05 08:17:59', 0);
INSERT INTO `sys_dict_item` VALUES (19, 8, '已关闭', '4', 'CLOSED', 5, '0', NULL, '2026-06-05 08:17:59', '2026-06-05 08:17:59', 0);
INSERT INTO `sys_dict_item` VALUES (20, 8, '已过期', '5', 'EXPIRED', 6, '0', NULL, '2026-06-05 08:17:59', '2026-06-05 08:17:59', 0);
INSERT INTO `sys_dict_item` VALUES (21, 9, '待报价', '0', '0', 1, '0', '报价单级别', '2026-06-05 08:17:59', '2026-06-07 13:16:35', 0);
INSERT INTO `sys_dict_item` VALUES (22, 9, '已报价', '1', '1', 2, '0', '报价单级别', '2026-06-05 08:17:59', '2026-06-07 13:16:41', 0);
INSERT INTO `sys_dict_item` VALUES (23, 9, '平台比价中', '2', '2', 3, '0', '报价单级别', '2026-06-05 08:17:59', '2026-06-07 13:16:55', 0);
INSERT INTO `sys_dict_item` VALUES (24, 9, '已中标', '3', '3', 4, '0', '仅用于明细级别', '2026-06-05 08:17:59', '2026-06-07 13:17:00', 0);
INSERT INTO `sys_dict_item` VALUES (25, 9, '未中标', '4', '4', 5, '0', '仅用于明细级别', '2026-06-05 08:17:59', '2026-06-07 13:17:05', 0);
INSERT INTO `sys_dict_item` VALUES (26, 9, '已过期', '5', '5', 6, '0', '报价单级别', '2026-06-05 08:17:59', '2026-06-07 13:16:12', 0);
INSERT INTO `sys_dict_item` VALUES (27, 10, '待配送', '0', '0', 1, '0', '', '2026-06-05 08:17:59', '2026-06-11 08:40:24', 0);
INSERT INTO `sys_dict_item` VALUES (28, 10, '待配货', '1', '1', 2, '0', '', '2026-06-05 08:17:59', '2026-06-11 08:40:17', 0);
INSERT INTO `sys_dict_item` VALUES (29, 10, '配货完成', '2', '2', 3, '0', '', '2026-06-05 08:17:59', '2026-06-11 08:40:13', 0);
INSERT INTO `sys_dict_item` VALUES (30, 10, '已发货', '3', '3', 4, '0', '', '2026-06-05 08:17:59', '2026-06-11 08:40:08', 0);
INSERT INTO `sys_dict_item` VALUES (31, 10, '门店待收货', '4', '4', 5, '0', '', '2026-06-05 08:17:59', '2026-06-11 08:40:03', 0);
INSERT INTO `sys_dict_item` VALUES (32, 10, '已完结', '5', '5', 6, '0', '', '2026-06-05 08:17:59', '2026-06-11 08:39:58', 0);
INSERT INTO `sys_dict_item` VALUES (33, 10, '履约异常', '6', '6', 7, '0', '', '2026-06-05 08:17:59', '2026-06-11 08:39:46', 0);
INSERT INTO `sys_dict_item` VALUES (34, 11, '启用', '0', 'ENABLED', 1, '0', NULL, '2026-06-05 08:17:59', '2026-06-05 08:17:59', 0);
INSERT INTO `sys_dict_item` VALUES (35, 11, '禁用', '1', 'DISABLED', 2, '0', NULL, '2026-06-05 08:17:59', '2026-06-05 08:17:59', 0);
INSERT INTO `sys_dict_item` VALUES (36, 12, '待审核', '0', 'PENDING', 1, '0', NULL, '2026-06-05 08:17:59', '2026-06-05 08:17:59', 0);
INSERT INTO `sys_dict_item` VALUES (37, 12, '已通过', '1', 'APPROVED', 2, '0', NULL, '2026-06-05 08:17:59', '2026-06-05 08:17:59', 0);
INSERT INTO `sys_dict_item` VALUES (38, 12, '已驳回', '2', 'REJECTED', 3, '0', NULL, '2026-06-05 08:17:59', '2026-06-05 08:17:59', 0);
INSERT INTO `sys_dict_item` VALUES (137, 12, '已撤回', '3', 'WITHDRAWN', 4, '0', NULL, '2026-11-02 00:00:00', '2026-11-02 00:00:00', 0);
INSERT INTO `sys_dict_item` VALUES (39, 13, '启用', '0', '0', 1, '0', '', '2026-06-05 08:17:59', '2026-06-09 13:14:48', 0);
INSERT INTO `sys_dict_item` VALUES (40, 13, '禁用', '1', '1', 2, '0', '', '2026-06-05 08:17:59', '2026-06-09 13:14:58', 0);
INSERT INTO `sys_dict_item` VALUES (41, 14, '待处理', '0', 'PENDING', 1, '0', NULL, '2026-06-05 08:17:59', '2026-06-05 08:17:59', 0);
INSERT INTO `sys_dict_item` VALUES (42, 14, '已询价', '1', 'INQUIRED', 2, '0', NULL, '2026-06-05 08:17:59', '2026-06-05 08:17:59', 0);
INSERT INTO `sys_dict_item` VALUES (43, 14, '已完成', '2', 'COMPLETED', 3, '0', NULL, '2026-06-05 08:17:59', '2026-06-05 08:17:59', 0);
INSERT INTO `sys_dict_item` VALUES (44, 15, '未汇总', '0', 'NOT_AGGREGATED', 1, '0', NULL, '2026-06-05 08:17:59', '2026-06-05 08:17:59', 0);
INSERT INTO `sys_dict_item` VALUES (45, 15, '已汇总', '1', 'AGGREGATED', 2, '0', NULL, '2026-06-05 08:17:59', '2026-06-05 08:17:59', 0);
INSERT INTO `sys_dict_item` VALUES (46, 16, 'T+1 (次日达)', 'T+1', 'T_PLUS_1', 1, '0', '次日送达', '2026-06-05 10:35:47', '2026-06-05 10:35:47', 0);
INSERT INTO `sys_dict_item` VALUES (47, 16, 'T+2 (隔日达)', 'T+2', 'T_PLUS_2', 2, '0', '隔日送达', '2026-06-05 10:35:47', '2026-06-05 10:35:47', 0);
INSERT INTO `sys_dict_item` VALUES (48, 16, 'T+3 (3 天内)', 'T+3', 'T_PLUS_3', 3, '0', '3 天内送达', '2026-06-05 10:35:47', '2026-06-05 10:35:47', 0);
INSERT INTO `sys_dict_item` VALUES (49, 16, 'T+7 (一周内)', 'T+7', 'T_PLUS_7', 4, '0', '一周内送达', '2026-06-05 10:35:47', '2026-06-05 10:35:47', 0);
INSERT INTO `sys_dict_item` VALUES (50, 16, 'T+15 (半月内)', 'T+15', 'T_PLUS_15', 5, '0', '半月内送达', '2026-06-05 10:35:47', '2026-06-05 10:35:47', 0);
INSERT INTO `sys_dict_item` VALUES (51, 17, '快递配送', 'EXPRESS', 'EXPRESS', 1, '0', '通过快递公司配送', '2026-06-05 10:35:47', '2026-06-05 10:35:47', 0);
INSERT INTO `sys_dict_item` VALUES (52, 17, '物流配送', 'LOGISTICS', 'LOGISTICS', 2, '0', '通过物流公司配送', '2026-06-05 10:35:47', '2026-06-05 10:35:47', 0);
INSERT INTO `sys_dict_item` VALUES (53, 17, '自提', 'SELF_PICKUP', 'SELF_PICKUP', 3, '0', '采购方自行提取', '2026-06-05 10:35:47', '2026-06-05 10:35:47', 0);
INSERT INTO `sys_dict_item` VALUES (54, 17, '送货上门', 'DOOR_TO_DOOR', 'DOOR_TO_DOOR', 4, '0', '送货到指定地点', '2026-06-05 10:35:47', '2026-06-05 10:35:47', 0);
INSERT INTO `sys_dict_item` VALUES (55, 18, '无质保', 'NONE', 'NONE', 1, '0', '不提供质保服务', '2026-06-05 10:35:47', '2026-06-05 10:35:47', 0);
INSERT INTO `sys_dict_item` VALUES (56, 18, '7 天质保', 'DAYS_7', 'DAYS_7', 2, '0', '7 天质量保证期', '2026-06-05 10:35:47', '2026-06-05 10:35:47', 0);
INSERT INTO `sys_dict_item` VALUES (57, 18, '15 天质保', 'DAYS_15', 'DAYS_15', 3, '0', '15 天质量保证期', '2026-06-05 10:35:47', '2026-06-05 10:35:47', 0);
INSERT INTO `sys_dict_item` VALUES (58, 18, '30 天质保', 'DAYS_30', 'DAYS_30', 4, '0', '30 天质量保证期', '2026-06-05 10:35:47', '2026-06-05 10:35:47', 0);
INSERT INTO `sys_dict_item` VALUES (59, 18, '90 天质保', 'DAYS_90', 'DAYS_90', 5, '0', '90 天质量保证期', '2026-06-05 10:35:47', '2026-06-05 10:35:47', 0);
INSERT INTO `sys_dict_item` VALUES (60, 18, '180 天质保', 'DAYS_180', 'DAYS_180', 6, '0', '180 天质量保证期', '2026-06-05 10:35:47', '2026-06-05 10:35:47', 0);
INSERT INTO `sys_dict_item` VALUES (61, 18, '一年质保', 'YEAR_1', 'YEAR_1', 7, '0', '一年质量保证期', '2026-06-05 10:35:47', '2026-06-05 10:35:47', 0);
INSERT INTO `sys_dict_item` VALUES (62, 19, '普通', 'NORMAL', 'NORMAL', 1, '0', '普通紧急程度', '2026-06-05 10:40:20', '2026-06-05 10:40:20', 0);
INSERT INTO `sys_dict_item` VALUES (63, 19, '紧急', 'URGENT', 'URGENT', 2, '0', '紧急程度', '2026-06-05 10:40:20', '2026-06-05 10:40:20', 0);
INSERT INTO `sys_dict_item` VALUES (64, 19, '加急', 'EMERGENCY', 'EMERGENCY', 3, '0', '加急程度', '2026-06-05 10:40:20', '2026-06-05 10:40:20', 0);
INSERT INTO `sys_dict_item` VALUES (65, 19, '低', 'LOW', 'LOW', 4, '0', '低紧急程度', '2026-06-05 10:40:20', '2026-06-05 10:40:20', 0);
INSERT INTO `sys_dict_item` VALUES (66, 20, '华为云 OBS', 'HUAWEI_OBS', 'HUAWEI_OBS', 1, '0', '华为云对象存储服务', '2026-06-05 10:44:01', '2026-06-05 10:44:01', 0);
INSERT INTO `sys_dict_item` VALUES (67, 20, '阿里云 OSS', 'ALIYUN_OSS', 'ALIYUN_OSS', 2, '0', '阿里云对象存储服务', '2026-06-05 10:44:01', '2026-06-05 10:44:01', 0);
INSERT INTO `sys_dict_item` VALUES (68, 20, '七牛云 Kodo', 'QINIU_KODO', 'QINIU_KODO', 3, '0', '七牛云对象存储', '2026-06-05 10:44:01', '2026-06-05 10:44:01', 0);
INSERT INTO `sys_dict_item` VALUES (69, 20, '腾讯云 COS', 'TENCENT_COS', 'TENCENT_COS', 4, '0', '腾讯云对象存储', '2026-06-05 10:44:01', '2026-06-05 10:44:01', 0);
INSERT INTO `sys_dict_item` VALUES (70, 20, '百度云 BOS', 'BAIDU_BOS', 'BAIDU_BOS', 5, '0', '百度云对象存储', '2026-06-05 10:44:01', '2026-06-05 10:44:01', 0);
INSERT INTO `sys_dict_item` VALUES (71, 20, '又拍云 USS', 'UPYUN_USS', 'UPYUN_USS', 6, '0', '又拍云存储', '2026-06-05 10:44:01', '2026-06-05 10:44:01', 0);
INSERT INTO `sys_dict_item` VALUES (72, 20, 'Minio', 'MINIO', 'MINIO', 7, '0', 'Minio 对象存储', '2026-06-05 10:44:01', '2026-06-05 10:44:01', 0);
INSERT INTO `sys_dict_item` VALUES (73, 20, 'Amazon S3', 'AMAZON_S3', 'AMAZON_S3', 8, '0', '亚马逊 S3 对象存储', '2026-06-05 10:44:01', '2026-06-05 10:44:01', 0);
INSERT INTO `sys_dict_item` VALUES (74, 20, 'FTP', 'FTP', 'FTP', 9, '0', 'FTP 文件传输协议', '2026-06-05 10:44:01', '2026-06-05 10:44:01', 0);
INSERT INTO `sys_dict_item` VALUES (75, 20, 'SFTP', 'SFTP', 'SFTP', 10, '0', 'SFTP 安全文件传输协议', '2026-06-05 10:44:01', '2026-06-05 10:44:01', 0);
INSERT INTO `sys_dict_item` VALUES (76, 20, 'WebDAV', 'WEBDAV', 'WEBDAV', 11, '0', 'WebDAV 网络分布式创作和版本控制', '2026-06-05 10:44:01', '2026-06-05 10:44:01', 0);
INSERT INTO `sys_dict_item` VALUES (77, 20, 'Google Cloud Storage', 'GOOGLE_CLOUD_STORAGE', 'GOOGLE_CLOUD_STORAGE', 12, '0', '谷歌云存储', '2026-06-05 10:44:01', '2026-06-05 10:44:01', 0);
INSERT INTO `sys_dict_item` VALUES (78, 20, '本地存储', 'LOCAL', 'LOCAL', 13, '0', '本地文件存储', '2026-06-05 10:44:01', '2026-06-05 10:44:01', 0);
INSERT INTO `sys_dict_item` VALUES (79, 21, 'A级', 'A', 'A', 1, '0', '', '2026-06-07 12:48:58', '2026-06-07 12:49:46', 0);
INSERT INTO `sys_dict_item` VALUES (80, 21, 'B级', 'B', 'B', 2, '0', '', '2026-06-07 12:49:15', '2026-06-07 12:49:50', 0);
INSERT INTO `sys_dict_item` VALUES (81, 21, 'C级', 'C', 'C', 3, '0', '', '2026-06-07 12:49:30', '2026-06-07 12:49:54', 0);
INSERT INTO `sys_dict_item` VALUES (82, 22, '主供', '0', '0', 1, '0', '', '2026-06-07 12:51:19', '2026-06-07 12:51:19', 0);
INSERT INTO `sys_dict_item` VALUES (83, 22, '备选', '1', '1', 2, '0', '', '2026-06-07 12:51:35', '2026-06-07 12:51:35', 0);
INSERT INTO `sys_dict_item` VALUES (88, 24, '待处理', '0', '0', 0, '0', '', '2026-06-07 13:01:55', '2026-06-07 13:01:55', 0);
INSERT INTO `sys_dict_item` VALUES (89, 24, '处理中', '1', '1', 1, '0', '', '2026-06-07 13:02:17', '2026-06-07 13:02:17', 0);
INSERT INTO `sys_dict_item` VALUES (90, 24, '已解决', '2', '2', 2, '0', '', '2026-06-07 13:02:29', '2026-06-07 13:02:29', 0);
INSERT INTO `sys_dict_item` VALUES (91, 24, '已关闭', '3', '3', 3, '0', '', '2026-06-07 13:02:44', '2026-06-07 13:02:44', 0);
INSERT INTO `sys_dict_item` VALUES (92, 24, '已升级', '4', '4', 4, '0', '', '2026-06-07 13:02:57', '2026-06-07 13:02:57', 0);
INSERT INTO `sys_dict_item` VALUES (93, 25, '线上沟通解决', '0', '0', 0, '0', '', '2026-06-07 13:04:27', '2026-06-07 13:04:27', 0);
INSERT INTO `sys_dict_item` VALUES (94, 25, '终止并重新采购', '1', '1', 1, '0', '', '2026-06-07 13:04:38', '2026-06-07 13:04:38', 0);
INSERT INTO `sys_dict_item` VALUES (95, 25, '部分退款', '2', '2', 2, '0', '', '2026-06-07 13:04:50', '2026-06-07 13:04:50', 0);
INSERT INTO `sys_dict_item` VALUES (96, 25, '全额退款', '3', '3', 3, '0', '', '2026-06-07 13:05:03', '2026-06-07 13:05:03', 0);
INSERT INTO `sys_dict_item` VALUES (97, 25, '赔偿处理', '4', '4', 4, '0', '', '2026-06-07 13:05:15', '2026-06-07 13:05:15', 0);
INSERT INTO `sys_dict_item` VALUES (98, 26, '质量问题', 'QUALITY_ISSUE', 'QUALITY_ISSUE', 1, '0', '', '2026-06-07 13:06:18', '2026-06-07 13:06:18', 0);
INSERT INTO `sys_dict_item` VALUES (99, 26, '数量短缺', 'QUANTITY_SHORTAGE', 'QUANTITY_SHORTAGE', 2, '0', '', '2026-06-07 13:06:31', '2026-06-07 13:06:31', 0);
INSERT INTO `sys_dict_item` VALUES (100, 26, '错发商品', 'WRONG_PRODUCT', 'WRONG_PRODUCT', 3, '0', '', '2026-06-07 13:06:44', '2026-06-07 13:06:44', 0);
INSERT INTO `sys_dict_item` VALUES (101, 26, '延迟配送', 'DELAY_DELIVERY', 'DELAY_DELIVERY', 4, '0', '', '2026-06-07 13:07:02', '2026-06-07 13:07:02', 0);
INSERT INTO `sys_dict_item` VALUES (102, 26, '价格争议', 'PRICE_DISPUTE', 'PRICE_DISPUTE', 5, '0', '', '2026-06-07 13:07:15', '2026-06-07 13:07:15', 0);
INSERT INTO `sys_dict_item` VALUES (103, 26, '其他异常', 'OTHER', 'OTHER', 6, '0', '', '2026-06-07 13:07:30', '2026-06-07 13:07:30', 0);
INSERT INTO `sys_dict_item` VALUES (104, 27, '配货中', '0', '0', 1, '0', '', '2026-06-07 13:11:02', '2026-06-07 13:11:02', 0);
INSERT INTO `sys_dict_item` VALUES (105, 27, '配货完成', '1', '1', 2, '0', '', '2026-06-07 13:11:17', '2026-06-07 13:11:17', 0);
INSERT INTO `sys_dict_item` VALUES (106, 27, '已发货', '2', '2', 3, '0', '', '2026-06-07 13:11:30', '2026-06-07 13:11:30', 0);
INSERT INTO `sys_dict_item` VALUES (107, 9, '部分中标', '6', '6', 7, '0', '', '2026-06-07 13:15:47', '2026-06-07 13:15:47', 0);
INSERT INTO `sys_dict_item` VALUES (108, 9, '已关闭', '7', '7', 8, '0', '', '2026-06-07 13:16:02', '2026-06-07 13:16:02', 0);
INSERT INTO `sys_dict_item` VALUES (109, 28, '自动', '0', '0', 1, '0', '', '2026-06-07 16:55:53', '2026-06-07 16:55:53', 0);
INSERT INTO `sys_dict_item` VALUES (110, 28, '手动', '1', '1', 2, '0', '', '2026-06-07 16:56:06', '2026-06-07 16:56:06', 0);
INSERT INTO `sys_dict_item` VALUES (138, 28, '直接询价', '2', '2', 3, '0', '', '2026-11-02 12:35:00', '2026-11-02 12:35:00', 0);
INSERT INTO `sys_dict_item` VALUES (111, 29, '未读', '0', '0', 1, '0', '', '2026-06-07 17:15:50', '2026-06-07 17:15:50', 0);
INSERT INTO `sys_dict_item` VALUES (112, 29, '已读', '1', '1', 2, '0', '', '2026-06-07 17:16:07', '2026-06-07 17:16:07', 0);
INSERT INTO `sys_dict_item` VALUES (113, 30, '门店', '0', '0', 1, '0', '', '2026-06-07 17:19:11', '2026-06-07 17:19:11', 0);
INSERT INTO `sys_dict_item` VALUES (114, 30, '供应商', '1', '1', 2, '0', '', '2026-06-07 17:19:20', '2026-06-07 17:19:20', 0);
INSERT INTO `sys_dict_item` VALUES (115, 30, '管理员', '2', '2', 3, '0', '', '2026-06-07 17:19:28', '2026-06-07 17:19:28', 0);
INSERT INTO `sys_dict_item` VALUES (116, 31, '华北', '0', '0', 1, '0', '', '2026-06-07 18:24:53', '2026-06-07 18:24:53', 0);
INSERT INTO `sys_dict_item` VALUES (117, 31, '东北', '1', '1', 2, '0', '', '2026-06-07 18:25:12', '2026-06-07 18:25:12', 0);
INSERT INTO `sys_dict_item` VALUES (118, 31, '华东', '2', '2', 3, '0', '', '2026-06-07 18:25:30', '2026-06-07 18:25:30', 0);
INSERT INTO `sys_dict_item` VALUES (119, 31, '华中', '3', '3', 4, '0', '', '2026-06-07 18:25:47', '2026-06-07 18:25:47', 0);
INSERT INTO `sys_dict_item` VALUES (120, 31, '华南', '4', '4', 5, '0', '', '2026-06-07 18:26:05', '2026-06-07 18:26:05', 0);
INSERT INTO `sys_dict_item` VALUES (121, 31, '西南', '5', '5', 6, '0', '', '2026-06-07 18:26:23', '2026-06-07 18:26:23', 0);
INSERT INTO `sys_dict_item` VALUES (122, 31, '西北', '6', '6', 7, '0', '', '2026-06-07 18:26:37', '2026-06-07 18:26:37', 0);
INSERT INTO `sys_dict_item` VALUES (123, 32, '业务规则', 'business', 'business', 1, '0', '', '2026-06-07 18:47:53', '2026-06-07 18:47:53', 0);
INSERT INTO `sys_dict_item` VALUES (124, 32, '系统配置', 'system', 'system', 2, '0', '', '2026-06-07 18:48:02', '2026-06-07 18:48:02', 0);
INSERT INTO `sys_dict_item` VALUES (125, 32, '库存设置', 'inventory', 'inventory', 3, '0', '', '2026-06-07 18:48:17', '2026-06-07 18:48:17', 0);
INSERT INTO `sys_dict_item` VALUES (126, 32, '价格设置', 'price', 'price', 4, '0', '', '2026-06-07 18:48:30', '2026-06-07 18:48:30', 0);
INSERT INTO `sys_dict_item` VALUES (127, 33, '业务通知', 'business', 'business', 1, '0', '', '2026-06-07 19:01:27', '2026-06-07 19:01:27', 0);
INSERT INTO `sys_dict_item` VALUES (128, 33, '预警提醒', 'warning', 'warning', 2, '0', '', '2026-06-07 19:01:46', '2026-06-07 19:01:46', 0);
INSERT INTO `sys_dict_item` VALUES (129, 33, '系统消息', 'system', 'system', 3, '0', '', '2026-06-07 19:02:00', '2026-06-07 19:02:00', 0);
INSERT INTO `sys_dict_item` VALUES (130, 10, '部分收货', '7', '7', 8, '0', '', '2026-06-11 08:39:19', '2026-06-11 08:39:19', 0);
INSERT INTO `sys_dict_item` VALUES (131, 10, '部分异常', '8', '8', 9, '0', '', '2026-06-11 08:39:37', '2026-06-11 08:39:37', 0);
INSERT INTO `sys_dict_item` VALUES (132, 34, '待收货', '0', '0', 1, '0', '', '2026-06-11 18:09:28', '2026-06-11 18:09:28', 0);
INSERT INTO `sys_dict_item` VALUES (133, 34, '已收货', '1', '1', 2, '0', '', '2026-06-11 18:09:37', '2026-06-11 18:09:37', 0);
INSERT INTO `sys_dict_item` VALUES (134, 34, '部分收货', '2', '2', 3, '0', '', '2026-06-11 18:09:54', '2026-06-11 18:09:54', 0);
INSERT INTO `sys_dict_item` VALUES (135, 34, '异常', '3', '3', 4, '0', '', '2026-06-11 18:10:07', '2026-06-11 18:10:07', 0);

-- ----------------------------
-- Table structure for sys_distributed_lock
-- ----------------------------
DROP TABLE IF EXISTS `sys_distributed_lock`;
CREATE TABLE `sys_distributed_lock`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `lock_key` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '锁的唯一标识（如：定时任务名称）',
  `lock_id` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '锁的持有者ID（UUID）',
  `expire_time` datetime NOT NULL COMMENT '锁过期时间',
  `create_time` datetime NOT NULL COMMENT '创建时间',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_lock_key`(`lock_key` ASC) USING BTREE,
  INDEX `idx_expire_time`(`expire_time` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 46 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '分布式锁表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of sys_distributed_lock
-- ----------------------------

-- ----------------------------
-- Table structure for sys_log
-- ----------------------------
DROP TABLE IF EXISTS `sys_log`;
CREATE TABLE `sys_log`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '日志ID',
  `operator_id` bigint NULL DEFAULT NULL COMMENT '操作人ID',
  `operator_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '操作人姓名',
  `operation_type` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '操作类型',
  `operation_content` text CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL COMMENT '操作内容',
  `module` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '操作模块',
  `business_id` bigint NULL DEFAULT NULL COMMENT '关联业务ID',
  `ip` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '操作IP',
  `source` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT 'admin' COMMENT '操作来源：admin-管理后台, store-门店小程序, supplier-供应商小程序',
  `operation_time` datetime NULL DEFAULT NULL COMMENT '操作时间',
  `result` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '操作结果: 0-成功 1-失败',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_operator`(`operator_id` ASC) USING BTREE,
  INDEX `idx_module`(`module` ASC) USING BTREE,
  INDEX `idx_operation_time`(`operation_time` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 939 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '操作日志表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of sys_log
-- ----------------------------
INSERT INTO `sys_log` VALUES (586, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-10 17:26:09', '0', '2026-06-10 17:26:09', '2026-06-10 17:26:09', 0);
INSERT INTO `sys_log` VALUES (587, 1, 'supp_xinyuan', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_xinyuan\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-10 18:15:41', '0', '2026-06-10 18:15:41', '2026-06-10 18:15:41', 0);
INSERT INTO `sys_log` VALUES (588, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-10 18:16:36', '0', '2026-06-10 18:16:36', '2026-06-10 18:16:36', 0);
INSERT INTO `sys_log` VALUES (589, 1, 'store_bj_cy', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-06-12 00:00:00\",\"urgentLevel\":\"URGENT\",\"remark\":\"日常补货\",\"items\":[{\"productId\":1,\"quantity\":100,\"remark\":null},{\"productId\":2,\"quantity\":200,\"remark\":null},{\"productId\":3,\"quantity\":100,\"remark\":null},{\"productId\":4,\"quantity\":50,\"remark\":null},{\"productId\":5,\"quantity\":100,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-10 18:21:26', '0', '2026-06-10 18:21:26', '2026-06-10 18:21:26', 0);
INSERT INTO `sys_log` VALUES (590, 1, 'store_bj_cy', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-06-14 00:00:00\",\"urgentLevel\":\"URGENT\",\"remark\":\"紧急补货\",\"items\":[{\"productId\":2,\"quantity\":150,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-10 18:22:04', '0', '2026-06-10 18:22:04', '2026-06-10 18:22:04', 0);
INSERT INTO `sys_log` VALUES (591, 1, 'store_bj_cy', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-10 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"日常补货\",\"items\":[{\"productId\":3,\"quantity\":500,\"remark\":null},{\"productId\":6,\"quantity\":100,\"remark\":null},{\"productId\":7,\"quantity\":100,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-10 18:22:44', '0', '2026-06-10 18:22:44', '2026-06-10 18:22:44', 0);
INSERT INTO `sys_log` VALUES (592, 1, 'store_bj_cy', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-06-16 00:00:00\",\"urgentLevel\":\"EMERGENCY\",\"remark\":\"加急要货\",\"items\":[{\"productId\":4,\"quantity\":200,\"remark\":null},{\"productId\":8,\"quantity\":100,\"remark\":null},{\"productId\":9,\"quantity\":50,\"remark\":null},{\"productId\":11,\"quantity\":100,\"remark\":null},{\"productId\":12,\"quantity\":200,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-10 18:23:34', '0', '2026-06-10 18:23:34', '2026-06-10 18:23:34', 0);
INSERT INTO `sys_log` VALUES (593, 1, 'store_bj_cy', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-10 00:00:00\",\"urgentLevel\":\"LOW\",\"remark\":\"日常补货\",\"items\":[{\"productId\":5,\"quantity\":100,\"remark\":null},{\"productId\":8,\"quantity\":100,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-10 18:24:24', '0', '2026-06-10 18:24:24', '2026-06-10 18:24:24', 0);
INSERT INTO `sys_log` VALUES (594, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-10 19:12:04', '0', '2026-06-10 19:12:04', '2026-06-10 19:12:04', 0);
INSERT INTO `sys_log` VALUES (595, 2, 'store_bj_hd', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-08-10 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"\",\"items\":[{\"productId\":1,\"quantity\":100,\"remark\":null},{\"productId\":3,\"quantity\":120,\"remark\":null},{\"productId\":5,\"quantity\":300,\"remark\":null},{\"productId\":6,\"quantity\":100,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-10 19:12:37', '0', '2026-06-10 19:12:37', '2026-06-10 19:12:37', 0);
INSERT INTO `sys_log` VALUES (596, 2, 'store_bj_hd', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-10 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"日常补货\",\"items\":[{\"productId\":3,\"quantity\":200,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-10 19:13:04', '0', '2026-06-10 19:13:04', '2026-06-10 19:13:04', 0);
INSERT INTO `sys_log` VALUES (597, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-10 19:13:19', '0', '2026-06-10 19:13:19', '2026-06-10 19:13:19', 0);
INSERT INTO `sys_log` VALUES (598, 1, 'admin', '审核', '审核要货单 | 参数: {\"id\":41,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-10 19:13:26', '0', '2026-06-10 19:13:26', '2026-06-10 19:13:26', 0);
INSERT INTO `sys_log` VALUES (599, 1, 'admin', '审核', '审核要货单 | 参数: {\"id\":42,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-10 19:13:30', '0', '2026-06-10 19:13:30', '2026-06-10 19:13:30', 0);
INSERT INTO `sys_log` VALUES (600, 1, 'admin', '审核', '审核要货单 | 参数: {\"id\":43,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-10 19:13:32', '0', '2026-06-10 19:13:32', '2026-06-10 19:13:32', 0);
INSERT INTO `sys_log` VALUES (601, 1, 'admin', '审核', '审核要货单 | 参数: {\"id\":44,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-10 19:13:34', '0', '2026-06-10 19:13:34', '2026-06-10 19:13:34', 0);
INSERT INTO `sys_log` VALUES (602, 1, 'admin', '审核', '审核要货单 | 参数: {\"id\":45,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-10 19:13:36', '0', '2026-06-10 19:13:36', '2026-06-10 19:13:36', 0);
INSERT INTO `sys_log` VALUES (603, 1, 'admin', '审核', '审核要货单 | 参数: {\"id\":46,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-10 19:13:39', '0', '2026-06-10 19:13:39', '2026-06-10 19:13:39', 0);
INSERT INTO `sys_log` VALUES (604, 1, 'admin', '审核', '审核要货单 | 参数: {\"id\":47,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-10 19:13:45', '0', '2026-06-10 19:13:45', '2026-06-10 19:13:45', 0);
INSERT INTO `sys_log` VALUES (605, 1, 'admin', '新增', '自动创建询价单 | 参数: {\"productIds\":[1,2,3],\"deadline\":\"2026-06-30 00:00:00\",\"validDays\":7,\"supplyRequirement\":\"商品需保证质量达标\"}', '询价管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-10 19:14:41', '0', '2026-06-10 19:14:41', '2026-06-10 19:14:41', 0);
INSERT INTO `sys_log` VALUES (606, 1, 'admin', '新增', '自动创建询价单 | 参数: {\"productIds\":[4,5,6,7],\"deadline\":\"2026-06-24 16:00:00\",\"validDays\":7,\"supplyRequirement\":\"商品需保证品质\"}', '询价管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-10 19:15:30', '0', '2026-06-10 19:15:30', '2026-06-10 19:15:30', 0);
INSERT INTO `sys_log` VALUES (607, 1, 'admin', '新增', '自动创建询价单 | 参数: {\"productIds\":[8],\"deadline\":\"2026-06-17 14:00:00\",\"validDays\":7,\"supplyRequirement\":\"品质保证\"}', '询价管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-10 19:16:00', '0', '2026-06-10 19:16:00', '2026-06-10 19:16:00', 0);
INSERT INTO `sys_log` VALUES (608, 1, 'admin', '新增', '自动创建询价单 | 参数: {\"productIds\":[9],\"deadline\":\"2026-06-18 00:00:00\",\"validDays\":7,\"supplyRequirement\":\"果蔬大小一致，品相完美\"}', '询价管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-10 19:16:33', '0', '2026-06-10 19:16:33', '2026-06-10 19:16:33', 0);
INSERT INTO `sys_log` VALUES (609, 1, 'admin', '新增', '自动创建询价单 | 参数: {\"productIds\":[11],\"deadline\":\"2026-06-23 13:00:00\",\"validDays\":7,\"supplyRequirement\":\"保证商品在有效保质期内\"}', '询价管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-10 19:17:01', '0', '2026-06-10 19:17:01', '2026-06-10 19:17:01', 0);
INSERT INTO `sys_log` VALUES (610, 1, 'admin', '新增', '自动创建询价单 | 参数: {\"productIds\":[12],\"deadline\":\"2026-06-24 00:00:00\",\"validDays\":7,\"supplyRequirement\":\"正品保证\"}', '询价管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-10 19:17:14', '0', '2026-06-10 19:17:14', '2026-06-10 19:17:14', 0);
INSERT INTO `sys_log` VALUES (611, 1, 'supp_xinyuan', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_xinyuan\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-10 19:17:57', '0', '2026-06-10 19:17:57', '2026-06-10 19:17:57', 0);
INSERT INTO `sys_log` VALUES (612, 1, 'supp_xinyuan', '提交报价', '供应商提交报价，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":57,\"supplyCycle\":\"T+3\",\"deliveryMode\":\"LOGISTICS\",\"afterSaleDesc\":\"保证商品在有效保质期内\",\"items\":[{\"inquiryItemId\":103,\"productId\":11,\"productName\":\"蒙牛纯牛奶\",\"productCode\":\"P0011\",\"specification\":\"250ml*24盒\",\"unit\":\"BOX\",\"unitPrice\":55,\"quantity\":100,\"maxSupplyQuantity\":200,\"warranty\":\"DAYS_30\",\"remark\":null,\"productImage\":[],\"productVideo\":[]}]}', '供应商报价', NULL, '127.0.0.1', 'supplier', '2026-06-10 19:18:36', '0', '2026-06-10 19:18:36', '2026-06-10 19:18:36', 0);
INSERT INTO `sys_log` VALUES (613, 1, 'supp_xinyuan', '提交报价', '供应商提交报价，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":54,\"supplyCycle\":\"T+7\",\"deliveryMode\":\"LOGISTICS\",\"afterSaleDesc\":\"商品需保证品质\",\"items\":[{\"inquiryItemId\":97,\"productId\":4,\"productName\":\"奥利奥饼干\",\"productCode\":\"P0004\",\"specification\":\"388g*12盒\",\"unit\":\"BOX\",\"unitPrice\":250,\"quantity\":250,\"maxSupplyQuantity\":250,\"warranty\":\"DAYS_30\",\"remark\":null,\"productImage\":[],\"productVideo\":[]}]}', '供应商报价', NULL, '127.0.0.1', 'supplier', '2026-06-10 19:19:10', '1', '2026-06-10 19:19:10', '2026-06-10 19:19:10', 0);
INSERT INTO `sys_log` VALUES (614, 1, 'supp_xinyuan', '提交报价', '供应商提交报价，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":54,\"supplyCycle\":\"T+2\",\"deliveryMode\":\"LOGISTICS\",\"afterSaleDesc\":\"商品需保证品质\",\"items\":[{\"inquiryItemId\":97,\"productId\":4,\"productName\":\"奥利奥饼干\",\"productCode\":\"P0004\",\"specification\":\"388g*12盒\",\"unit\":\"BOX\",\"unitPrice\":200,\"quantity\":250,\"maxSupplyQuantity\":300,\"warranty\":\"NONE\",\"remark\":null,\"productImage\":[],\"productVideo\":[]}]}', '供应商报价', NULL, '127.0.0.1', 'supplier', '2026-06-10 19:20:43', '1', '2026-06-10 19:20:43', '2026-06-10 19:20:43', 0);
INSERT INTO `sys_log` VALUES (615, 1, 'supp_xinyuan', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_xinyuan\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-10 19:22:19', '0', '2026-06-10 19:22:19', '2026-06-10 19:22:19', 0);
INSERT INTO `sys_log` VALUES (616, 1, 'supp_xinyuan', '提交报价', '供应商提交报价，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":54,\"supplyCycle\":\"T+3\",\"deliveryMode\":\"LOGISTICS\",\"afterSaleDesc\":\"商品需保证品质\",\"items\":[{\"inquiryItemId\":97,\"productId\":4,\"productName\":\"奥利奥饼干\",\"productCode\":\"P0004\",\"specification\":\"388g*12盒\",\"unit\":\"BOX\",\"unitPrice\":200,\"quantity\":250,\"maxSupplyQuantity\":1000,\"warranty\":\"NONE\",\"remark\":null,\"productImage\":[],\"productVideo\":[]}]}', '供应商报价', NULL, '127.0.0.1', 'supplier', '2026-06-10 19:22:44', '0', '2026-06-10 19:22:44', '2026-06-10 19:22:44', 0);
INSERT INTO `sys_log` VALUES (617, 2, 'supp_hengtong', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_hengtong\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-10 19:23:28', '0', '2026-06-10 19:23:28', '2026-06-10 19:23:28', 0);
INSERT INTO `sys_log` VALUES (618, 3, 'supp_huanan', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_huanan\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-10 19:24:39', '0', '2026-06-10 19:24:39', '2026-06-10 19:24:39', 0);
INSERT INTO `sys_log` VALUES (619, 3, 'supp_huanan', '提交报价', '供应商提交报价，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":55,\"supplyCycle\":\"T+3\",\"deliveryMode\":\"EXPRESS\",\"afterSaleDesc\":\"品质保证\",\"items\":[{\"inquiryItemId\":101,\"productId\":8,\"productName\":\"海天酱油\",\"productCode\":\"P0008\",\"specification\":\"1.9L*6瓶\",\"unit\":\"BOX\",\"unitPrice\":250,\"quantity\":200,\"maxSupplyQuantity\":200,\"warranty\":\"NONE\",\"remark\":null,\"productImage\":[],\"productVideo\":[]}]}', '供应商报价', NULL, '127.0.0.1', 'supplier', '2026-06-10 19:25:01', '0', '2026-06-10 19:25:01', '2026-06-10 19:25:01', 0);
INSERT INTO `sys_log` VALUES (620, 3, 'supp_huanan', '提交报价', '供应商提交报价，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":54,\"supplyCycle\":\"T+3\",\"deliveryMode\":\"DOOR_TO_DOOR\",\"afterSaleDesc\":\"商品需保证品质\",\"items\":[{\"inquiryItemId\":100,\"productId\":7,\"productName\":\"金龙鱼调和油\",\"productCode\":\"P0007\",\"specification\":\"5L*4桶\",\"unit\":\"BOX\",\"unitPrice\":150,\"quantity\":100,\"maxSupplyQuantity\":1000,\"warranty\":\"DAYS_15\",\"remark\":null,\"productImage\":[],\"productVideo\":[]}]}', '供应商报价', NULL, '127.0.0.1', 'supplier', '2026-06-10 19:25:30', '0', '2026-06-10 19:25:30', '2026-06-10 19:25:30', 0);
INSERT INTO `sys_log` VALUES (621, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-10 19:25:40', '0', '2026-06-10 19:25:40', '2026-06-10 19:25:40', 0);
INSERT INTO `sys_log` VALUES (622, 4, 'supp_jiamei', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_jiamei\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-10 19:26:20', '0', '2026-06-10 19:26:20', '2026-06-10 19:26:20', 0);
INSERT INTO `sys_log` VALUES (623, 4, 'supp_jiamei', '提交报价', '供应商提交报价，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":56,\"supplyCycle\":\"T+3\",\"deliveryMode\":\"DOOR_TO_DOOR\",\"afterSaleDesc\":\"果蔬大小一致，品相完美\",\"items\":[{\"inquiryItemId\":102,\"productId\":9,\"productName\":\"红富士苹果\",\"productCode\":\"P0009\",\"specification\":\"10斤装\",\"unit\":\"BOX\",\"unitPrice\":150,\"quantity\":50,\"maxSupplyQuantity\":500,\"warranty\":\"NONE\",\"remark\":null,\"productImage\":[],\"productVideo\":[]}]}', '供应商报价', NULL, '127.0.0.1', 'supplier', '2026-06-10 19:26:45', '0', '2026-06-10 19:26:45', '2026-06-10 19:26:45', 0);
INSERT INTO `sys_log` VALUES (624, 4, 'supp_jiamei', '提交报价', '供应商提交报价，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":53,\"supplyCycle\":\"T+3\",\"deliveryMode\":\"LOGISTICS\",\"afterSaleDesc\":\"商品需保证质量达标\",\"items\":[{\"inquiryItemId\":94,\"productId\":1,\"productName\":\"农夫山泉矿泉水\",\"productCode\":\"P0001\",\"specification\":\"550ml*24瓶\",\"unit\":\"BOX\",\"unitPrice\":100,\"quantity\":200,\"maxSupplyQuantity\":2000,\"warranty\":\"DAYS_7\",\"remark\":null,\"productImage\":[],\"productVideo\":[]}]}', '供应商报价', NULL, '127.0.0.1', 'supplier', '2026-06-10 19:27:19', '0', '2026-06-10 19:27:19', '2026-06-10 19:27:19', 0);
INSERT INTO `sys_log` VALUES (625, 1, 'admin', '下单', '择优下单，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":57}', '采购管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-10 19:27:40', '0', '2026-06-10 19:27:40', '2026-06-10 19:27:40', 0);
INSERT INTO `sys_log` VALUES (626, 1, 'admin', '下单', '择优下单，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":56}', '采购管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-10 19:27:55', '0', '2026-06-10 19:27:55', '2026-06-10 19:27:55', 0);
INSERT INTO `sys_log` VALUES (627, 1, 'admin', '下单', '择优下单，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":53}', '采购管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-10 19:28:13', '0', '2026-06-10 19:28:13', '2026-06-10 19:28:13', 0);
INSERT INTO `sys_log` VALUES (628, 1, 'admin', '下单', '择优下单，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":55}', '采购管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-10 19:28:27', '0', '2026-06-10 19:28:27', '2026-06-10 19:28:27', 0);
INSERT INTO `sys_log` VALUES (629, 4, 'supp_jiamei', '配货', '供应商配货完成登记，订单ID: #{#id} | 参数: 23, {\"remark\":null}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-10 19:28:59', '0', '2026-06-10 19:28:59', '2026-06-10 19:28:59', 0);
INSERT INTO `sys_log` VALUES (630, 4, 'supp_jiamei', '发货', '供应商发货登记，订单ID: #{#id} | 参数: 23, {\"shipDetails\":[{\"storeId\":1,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"},{\"storeId\":2,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"}]}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-10 19:29:29', '0', '2026-06-10 19:29:29', '2026-06-10 19:29:29', 0);
INSERT INTO `sys_log` VALUES (631, 4, 'supp_jiamei', '配货', '供应商配货完成登记，订单ID: #{#id} | 参数: 22, {\"remark\":null}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-10 19:29:36', '0', '2026-06-10 19:29:36', '2026-06-10 19:29:36', 0);
INSERT INTO `sys_log` VALUES (632, 4, 'supp_jiamei', '发货', '供应商发货登记，订单ID: #{#id} | 参数: 22, {\"shipDetails\":[{\"storeId\":1,\"deliveryType\":\"DOOR_TO_DOOR\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"}]}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-10 19:29:50', '0', '2026-06-10 19:29:50', '2026-06-10 19:29:50', 0);
INSERT INTO `sys_log` VALUES (633, 3, 'supp_huanan', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_huanan\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-10 19:30:14', '0', '2026-06-10 19:30:14', '2026-06-10 19:30:14', 0);
INSERT INTO `sys_log` VALUES (634, 3, 'supp_huanan', '配货', '供应商配货完成登记，订单ID: #{#id} | 参数: 24, {\"remark\":null}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-10 19:30:22', '0', '2026-06-10 19:30:22', '2026-06-10 19:30:22', 0);
INSERT INTO `sys_log` VALUES (635, 3, 'supp_huanan', '发货', '供应商发货登记，订单ID: #{#id} | 参数: 24, {\"shipDetails\":[{\"storeId\":1,\"deliveryType\":\"EXPRESS\",\"logisticsCompany\":\"顺丰速运\",\"trackingNo\":\"58264598752585521\",\"remark\":null}]}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-10 19:30:37', '0', '2026-06-10 19:30:37', '2026-06-10 19:30:37', 0);
INSERT INTO `sys_log` VALUES (636, 2, 'supp_hengtong', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_hengtong\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-10 19:31:03', '0', '2026-06-10 19:31:03', '2026-06-10 19:31:03', 0);
INSERT INTO `sys_log` VALUES (637, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-10 19:33:51', '0', '2026-06-10 19:33:51', '2026-06-10 19:33:51', 0);
INSERT INTO `sys_log` VALUES (638, 1, 'store_bj_cy', '确认收货', '确认收货，订单ID: #{#id} | 参数: 24, {\"items\":[{\"orderItemId\":38,\"receivedQuantity\":200,\"qualityStatus\":\"QUALIFIED\"}],\"remark\":\"\"}', '门店收货', NULL, '127.0.0.1', 'store', '2026-06-10 19:34:04', '0', '2026-06-10 19:34:04', '2026-06-10 19:34:04', 0);
INSERT INTO `sys_log` VALUES (639, 1, 'store_bj_cy', '确认收货', '确认收货，订单ID: #{#id} | 参数: 23, {\"items\":[{\"orderItemId\":36,\"receivedQuantity\":100,\"qualityStatus\":\"QUALIFIED\"}],\"remark\":\"\"}', '门店收货', NULL, '127.0.0.1', 'store', '2026-06-10 19:34:08', '0', '2026-06-10 19:34:08', '2026-06-10 19:34:08', 0);
INSERT INTO `sys_log` VALUES (640, 1, 'store_bj_cy', '新增', '门店提交异常工单，订单ID: #{#orderId} | 参数: 22, {\"abnormalType\":\"QUALITY_ISSUE\",\"description\":\"有腐败是苹果\",\"evidenceImages\":null,\"evidenceFiles\":null}', '门店异常', NULL, '127.0.0.1', 'store', '2026-06-10 19:34:45', '0', '2026-06-10 19:34:45', '2026-06-10 19:34:45', 0);
INSERT INTO `sys_log` VALUES (641, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-10 19:36:02', '0', '2026-06-10 19:36:02', '2026-06-10 19:36:02', 0);
INSERT INTO `sys_log` VALUES (642, 4, 'supp_jiamei', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_jiamei\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-10 19:38:11', '0', '2026-06-10 19:38:11', '2026-06-10 19:38:11', 0);
INSERT INTO `sys_log` VALUES (643, 1, 'store_bj_cy', '处理', '管理员处理异常，异常ID: #{#abnormalId} | 参数: 5, {\"handleMethod\":4,\"refundAmount\":null,\"compensationAmount\":2000,\"adminRemark\":\"供应商赔偿解决处理\"}', '异常管理', NULL, '0:0:0:0:0:0:0:1', 'store', '2026-06-10 19:39:52', '0', '2026-06-10 19:39:52', '2026-06-10 19:39:52', 0);
INSERT INTO `sys_log` VALUES (644, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 08:27:58', '0', '2026-06-11 08:27:58', '2026-06-11 08:27:58', 0);
INSERT INTO `sys_log` VALUES (645, 1, 'admin', '新增', '新增字典项: #{#vo.itemLabel} | 参数: {\"categoryCode\":\"purchase_order_status\",\"label\":\"部分收货\",\"value\":\"7\",\"itemCode\":\"7\",\"sortOrder\":8,\"status\":\"0\",\"remark\":\"\"}', '系统', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 08:39:19', '0', '2026-06-11 08:39:19', '2026-06-11 08:39:19', 0);
INSERT INTO `sys_log` VALUES (646, 1, 'admin', '新增', '新增字典项: #{#vo.itemLabel} | 参数: {\"categoryCode\":\"purchase_order_status\",\"label\":\"部分异常\",\"value\":\"8\",\"itemCode\":\"8\",\"sortOrder\":9,\"status\":\"0\",\"remark\":\"\"}', '系统', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 08:39:37', '0', '2026-06-11 08:39:37', '2026-06-11 08:39:37', 0);
INSERT INTO `sys_log` VALUES (647, 1, 'admin', '修改', '修改字典项: #{#vo.itemLabel} | 参数: 33, {\"categoryCode\":null,\"label\":\"履约异常\",\"value\":\"6\",\"itemCode\":\"6\",\"sortOrder\":7,\"status\":\"0\",\"remark\":\"\"}', '系统', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 08:39:47', '0', '2026-06-11 08:39:47', '2026-06-11 08:39:47', 0);
INSERT INTO `sys_log` VALUES (648, 1, 'admin', '修改', '修改字典项: #{#vo.itemLabel} | 参数: 32, {\"categoryCode\":null,\"label\":\"已完结\",\"value\":\"5\",\"itemCode\":\"5\",\"sortOrder\":6,\"status\":\"0\",\"remark\":\"\"}', '系统', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 08:39:58', '0', '2026-06-11 08:39:58', '2026-06-11 08:39:58', 0);
INSERT INTO `sys_log` VALUES (649, 1, 'admin', '修改', '修改字典项: #{#vo.itemLabel} | 参数: 31, {\"categoryCode\":null,\"label\":\"门店待收货\",\"value\":\"4\",\"itemCode\":\"4\",\"sortOrder\":5,\"status\":\"0\",\"remark\":\"\"}', '系统', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 08:40:03', '0', '2026-06-11 08:40:03', '2026-06-11 08:40:03', 0);
INSERT INTO `sys_log` VALUES (650, 1, 'admin', '修改', '修改字典项: #{#vo.itemLabel} | 参数: 30, {\"categoryCode\":null,\"label\":\"已发货\",\"value\":\"3\",\"itemCode\":\"3\",\"sortOrder\":4,\"status\":\"0\",\"remark\":\"\"}', '系统', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 08:40:09', '0', '2026-06-11 08:40:09', '2026-06-11 08:40:09', 0);
INSERT INTO `sys_log` VALUES (651, 1, 'admin', '修改', '修改字典项: #{#vo.itemLabel} | 参数: 29, {\"categoryCode\":null,\"label\":\"配货完成\",\"value\":\"2\",\"itemCode\":\"2\",\"sortOrder\":3,\"status\":\"0\",\"remark\":\"\"}', '系统', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 08:40:13', '0', '2026-06-11 08:40:13', '2026-06-11 08:40:13', 0);
INSERT INTO `sys_log` VALUES (652, 1, 'admin', '修改', '修改字典项: #{#vo.itemLabel} | 参数: 28, {\"categoryCode\":null,\"label\":\"待配货\",\"value\":\"1\",\"itemCode\":\"1\",\"sortOrder\":2,\"status\":\"0\",\"remark\":\"\"}', '系统', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 08:40:17', '0', '2026-06-11 08:40:17', '2026-06-11 08:40:17', 0);
INSERT INTO `sys_log` VALUES (653, 1, 'admin', '修改', '修改字典项: #{#vo.itemLabel} | 参数: 27, {\"categoryCode\":null,\"label\":\"待配送\",\"value\":\"0\",\"itemCode\":\"0\",\"sortOrder\":1,\"status\":\"0\",\"remark\":\"\"}', '系统', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 08:40:24', '0', '2026-06-11 08:40:24', '2026-06-11 08:40:24', 0);
INSERT INTO `sys_log` VALUES (654, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 08:43:17', '0', '2026-06-11 08:43:17', '2026-06-11 08:43:17', 0);
INSERT INTO `sys_log` VALUES (655, 1, 'store_bj_cy', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-11 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"正常进度补货\",\"items\":[{\"productId\":1,\"quantity\":30,\"remark\":null},{\"productId\":2,\"quantity\":70,\"remark\":null},{\"productId\":3,\"quantity\":100,\"remark\":null},{\"productId\":4,\"quantity\":100,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-11 08:44:03', '0', '2026-06-11 08:44:03', '2026-06-11 08:44:03', 0);
INSERT INTO `sys_log` VALUES (656, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 08:44:31', '0', '2026-06-11 08:44:31', '2026-06-11 08:44:31', 0);
INSERT INTO `sys_log` VALUES (657, 2, 'store_bj_hd', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-08-11 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"正常补货\",\"items\":[{\"productId\":1,\"quantity\":100,\"remark\":null},{\"productId\":2,\"quantity\":200,\"remark\":null},{\"productId\":3,\"quantity\":200,\"remark\":null},{\"productId\":4,\"quantity\":100,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-11 08:45:19', '0', '2026-06-11 08:45:19', '2026-06-11 08:45:19', 0);
INSERT INTO `sys_log` VALUES (658, 3, 'store_sh_pd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_sh_pd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 08:45:41', '0', '2026-06-11 08:45:41', '2026-06-11 08:45:41', 0);
INSERT INTO `sys_log` VALUES (659, 3, 'store_sh_pd', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-10 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"正常补货\",\"items\":[{\"productId\":1,\"quantity\":200,\"remark\":null},{\"productId\":2,\"quantity\":300,\"remark\":null},{\"productId\":3,\"quantity\":100,\"remark\":null},{\"productId\":4,\"quantity\":200,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-11 08:46:26', '0', '2026-06-11 08:46:26', '2026-06-11 08:46:26', 0);
INSERT INTO `sys_log` VALUES (660, 4, 'store_gz_th', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_gz_th\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 08:46:49', '0', '2026-06-11 08:46:49', '2026-06-11 08:46:49', 0);
INSERT INTO `sys_log` VALUES (661, 4, 'store_gz_th', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-11 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"正常补货\",\"items\":[{\"productId\":1,\"quantity\":100,\"remark\":null},{\"productId\":2,\"quantity\":200,\"remark\":null},{\"productId\":3,\"quantity\":300,\"remark\":null},{\"productId\":4,\"quantity\":200,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-11 08:47:23', '0', '2026-06-11 08:47:23', '2026-06-11 08:47:23', 0);
INSERT INTO `sys_log` VALUES (662, 5, 'store_sz_ns', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_sz_ns\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 08:47:48', '0', '2026-06-11 08:47:48', '2026-06-11 08:47:48', 0);
INSERT INTO `sys_log` VALUES (663, 5, 'store_sz_ns', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-11 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"正常补货\",\"items\":[{\"productId\":1,\"quantity\":300,\"remark\":null},{\"productId\":2,\"quantity\":200,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-11 08:48:15', '0', '2026-06-11 08:48:15', '2026-06-11 08:48:15', 0);
INSERT INTO `sys_log` VALUES (664, 1, 'store_bj_cy', '审核', '审核要货单 | 参数: {\"id\":48,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'store', '2026-06-11 08:48:32', '0', '2026-06-11 08:48:32', '2026-06-11 08:48:32', 0);
INSERT INTO `sys_log` VALUES (665, 1, 'store_bj_cy', '审核', '审核要货单 | 参数: {\"id\":49,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'store', '2026-06-11 08:48:35', '0', '2026-06-11 08:48:35', '2026-06-11 08:48:35', 0);
INSERT INTO `sys_log` VALUES (666, 1, 'store_bj_cy', '审核', '审核要货单 | 参数: {\"id\":50,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'store', '2026-06-11 08:48:39', '0', '2026-06-11 08:48:39', '2026-06-11 08:48:39', 0);
INSERT INTO `sys_log` VALUES (667, 1, 'store_bj_cy', '审核', '审核要货单 | 参数: {\"id\":51,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'store', '2026-06-11 08:48:41', '0', '2026-06-11 08:48:41', '2026-06-11 08:48:41', 0);
INSERT INTO `sys_log` VALUES (668, 1, 'store_bj_cy', '审核', '审核要货单 | 参数: {\"id\":52,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'store', '2026-06-11 08:48:44', '0', '2026-06-11 08:48:44', '2026-06-11 08:48:44', 0);
INSERT INTO `sys_log` VALUES (669, 1, 'store_bj_cy', '新增', '自动创建询价单 | 参数: {\"productIds\":[1,2,3,4],\"deadline\":\"2026-06-30 00:00:00\",\"validDays\":7,\"supplyRequirement\":\"保证商品质量\"}', '询价管理', NULL, '0:0:0:0:0:0:0:1', 'store', '2026-06-11 08:49:20', '0', '2026-06-11 08:49:20', '2026-06-11 08:49:20', 0);
INSERT INTO `sys_log` VALUES (670, 1, 'supp_xinyuan', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_xinyuan\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-11 08:50:31', '0', '2026-06-11 08:50:31', '2026-06-11 08:50:31', 0);
INSERT INTO `sys_log` VALUES (671, 1, 'supp_xinyuan', '下单', '择优下单，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":59}', '采购管理', NULL, '0:0:0:0:0:0:0:1', 'supplier', '2026-06-11 08:53:36', '0', '2026-06-11 08:53:36', '2026-06-11 08:53:36', 0);
INSERT INTO `sys_log` VALUES (672, 1, 'supp_xinyuan', '配货', '供应商配货完成登记，订单ID: #{#id} | 参数: 25, {\"remark\":null}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-11 08:53:53', '0', '2026-06-11 08:53:53', '2026-06-11 08:53:53', 0);
INSERT INTO `sys_log` VALUES (673, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 08:55:00', '0', '2026-06-11 08:55:00', '2026-06-11 08:55:00', 0);
INSERT INTO `sys_log` VALUES (674, 1, 'store_bj_cy', '新增', '门店提交异常工单，订单ID: #{#orderId} | 参数: 25, {\"abnormalType\":\"QUALITY_ISSUE\",\"description\":\"部分商品存在质量问题\",\"evidenceImages\":null,\"evidenceFiles\":null}', '门店异常', NULL, '127.0.0.1', 'store', '2026-06-11 08:55:32', '0', '2026-06-11 08:55:32', '2026-06-11 08:55:32', 0);
INSERT INTO `sys_log` VALUES (675, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 09:10:04', '0', '2026-06-11 09:10:04', '2026-06-11 09:10:04', 0);
INSERT INTO `sys_log` VALUES (676, 1, 'store_bj_cy', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-11 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"正常合理补货\",\"items\":[{\"productId\":1,\"quantity\":200,\"remark\":null},{\"productId\":2,\"quantity\":300,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-11 09:10:51', '0', '2026-06-11 09:10:51', '2026-06-11 09:10:51', 0);
INSERT INTO `sys_log` VALUES (677, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 09:11:12', '0', '2026-06-11 09:11:12', '2026-06-11 09:11:12', 0);
INSERT INTO `sys_log` VALUES (678, 2, 'store_bj_hd', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-11 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"正常需求补货\",\"items\":[{\"productId\":1,\"quantity\":100,\"remark\":null},{\"productId\":2,\"quantity\":100,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-11 09:11:39', '0', '2026-06-11 09:11:39', '2026-06-11 09:11:39', 0);
INSERT INTO `sys_log` VALUES (679, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 09:11:51', '0', '2026-06-11 09:11:51', '2026-06-11 09:11:51', 0);
INSERT INTO `sys_log` VALUES (680, 1, 'admin', '审核', '审核要货单 | 参数: {\"id\":53,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 09:11:59', '0', '2026-06-11 09:11:59', '2026-06-11 09:11:59', 0);
INSERT INTO `sys_log` VALUES (681, 1, 'admin', '审核', '审核要货单 | 参数: {\"id\":54,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 09:12:01', '0', '2026-06-11 09:12:01', '2026-06-11 09:12:01', 0);
INSERT INTO `sys_log` VALUES (682, 1, 'admin', '新增', '自动创建询价单 | 参数: {\"productIds\":[1,2],\"deadline\":\"2026-06-30 18:00:00\",\"validDays\":7,\"supplyRequirement\":\"保证商品质量\"}', '询价管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 09:12:29', '0', '2026-06-11 09:12:29', '2026-06-11 09:12:29', 0);
INSERT INTO `sys_log` VALUES (683, 1, 'supp_xinyuan', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_xinyuan\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-11 09:13:07', '0', '2026-06-11 09:13:07', '2026-06-11 09:13:07', 0);
INSERT INTO `sys_log` VALUES (684, 1, 'supp_xinyuan', '下单', '择优下单，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":60}', '采购管理', NULL, '0:0:0:0:0:0:0:1', 'supplier', '2026-06-11 09:14:23', '0', '2026-06-11 09:14:23', '2026-06-11 09:14:23', 0);
INSERT INTO `sys_log` VALUES (685, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 09:14:51', '0', '2026-06-11 09:14:51', '2026-06-11 09:14:51', 0);
INSERT INTO `sys_log` VALUES (686, 1, 'supp_xinyuan', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_xinyuan\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-11 09:15:14', '0', '2026-06-11 09:15:14', '2026-06-11 09:15:14', 0);
INSERT INTO `sys_log` VALUES (687, 1, 'supp_xinyuan', '配货', '供应商配货完成登记，订单ID: #{#id} | 参数: 26, {\"remark\":null}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-11 09:15:20', '0', '2026-06-11 09:15:20', '2026-06-11 09:15:20', 0);
INSERT INTO `sys_log` VALUES (688, 1, 'supp_xinyuan', '发货', '供应商发货登记，订单ID: #{#id} | 参数: 26, {\"shipDetails\":[{\"storeId\":1,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"},{\"storeId\":2,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"}]}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-11 09:15:44', '0', '2026-06-11 09:15:44', '2026-06-11 09:15:44', 0);
INSERT INTO `sys_log` VALUES (689, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 09:16:08', '0', '2026-06-11 09:16:08', '2026-06-11 09:16:08', 0);
INSERT INTO `sys_log` VALUES (690, 1, 'store_bj_cy', '新增', '门店提交异常工单，订单ID: #{#orderId} | 参数: 26, {\"abnormalType\":\"QUALITY_ISSUE\",\"description\":\"部分商品存在质量问题\",\"evidenceImages\":null,\"evidenceFiles\":null}', '门店异常', NULL, '127.0.0.1', 'store', '2026-06-11 09:16:37', '0', '2026-06-11 09:16:37', '2026-06-11 09:16:37', 0);
INSERT INTO `sys_log` VALUES (691, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 10:43:35', '0', '2026-06-11 10:43:35', '2026-06-11 10:43:35', 0);
INSERT INTO `sys_log` VALUES (692, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 10:45:04', '0', '2026-06-11 10:45:04', '2026-06-11 10:45:04', 0);
INSERT INTO `sys_log` VALUES (693, 1, 'store_bj_cy', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-11 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"普通日常补货\",\"items\":[{\"productId\":1,\"quantity\":200,\"remark\":null},{\"productId\":2,\"quantity\":100,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-11 10:45:37', '0', '2026-06-11 10:45:37', '2026-06-11 10:45:37', 0);
INSERT INTO `sys_log` VALUES (694, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 10:46:00', '0', '2026-06-11 10:46:00', '2026-06-11 10:46:00', 0);
INSERT INTO `sys_log` VALUES (695, 2, 'store_bj_hd', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-08-11 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"普通日常补货\",\"items\":[{\"productId\":1,\"quantity\":300,\"remark\":null},{\"productId\":2,\"quantity\":200,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-11 10:46:30', '0', '2026-06-11 10:46:30', '2026-06-11 10:46:30', 0);
INSERT INTO `sys_log` VALUES (696, 1, 'supp_xinyuan', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_xinyuan\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-11 10:47:00', '0', '2026-06-11 10:47:00', '2026-06-11 10:47:00', 0);
INSERT INTO `sys_log` VALUES (697, 1, 'supp_xinyuan', '审核', '审核要货单 | 参数: {\"id\":55,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'supplier', '2026-06-11 10:47:16', '0', '2026-06-11 10:47:16', '2026-06-11 10:47:16', 0);
INSERT INTO `sys_log` VALUES (698, 1, 'supp_xinyuan', '审核', '审核要货单 | 参数: {\"id\":56,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'supplier', '2026-06-11 10:47:19', '0', '2026-06-11 10:47:19', '2026-06-11 10:47:19', 0);
INSERT INTO `sys_log` VALUES (699, 1, 'supp_xinyuan', '新增', '自动创建询价单 | 参数: {\"productIds\":[1,2],\"deadline\":\"2026-06-30 16:00:00\",\"validDays\":7,\"supplyRequirement\":\"保证商品质量\"}', '询价管理', NULL, '0:0:0:0:0:0:0:1', 'supplier', '2026-06-11 10:47:58', '0', '2026-06-11 10:47:58', '2026-06-11 10:47:58', 0);
INSERT INTO `sys_log` VALUES (700, 1, 'supp_xinyuan', '下单', '择优下单，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":61}', '采购管理', NULL, '0:0:0:0:0:0:0:1', 'supplier', '2026-06-11 10:49:17', '0', '2026-06-11 10:49:17', '2026-06-11 10:49:17', 0);
INSERT INTO `sys_log` VALUES (701, 1, 'supp_xinyuan', '配货', '供应商配货完成登记，订单ID: #{#id} | 参数: 27, {\"remark\":null}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-11 10:49:31', '0', '2026-06-11 10:49:31', '2026-06-11 10:49:31', 0);
INSERT INTO `sys_log` VALUES (702, 1, 'supp_xinyuan', '发货', '供应商发货登记，订单ID: #{#id} | 参数: 27, {\"shipDetails\":[{\"storeId\":1,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"},{\"storeId\":2,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"}]}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-11 10:49:51', '0', '2026-06-11 10:49:51', '2026-06-11 10:49:51', 0);
INSERT INTO `sys_log` VALUES (703, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 10:50:13', '0', '2026-06-11 10:50:13', '2026-06-11 10:50:13', 0);
INSERT INTO `sys_log` VALUES (704, 1, 'store_bj_cy', '新增', '门店提交异常工单，订单ID: #{#orderId} | 参数: 27, {\"abnormalType\":\"QUALITY_ISSUE\",\"description\":\"质量不过关\",\"evidenceImages\":null,\"evidenceFiles\":null}', '门店异常', NULL, '127.0.0.1', 'store', '2026-06-11 10:50:32', '0', '2026-06-11 10:50:32', '2026-06-11 10:50:32', 0);
INSERT INTO `sys_log` VALUES (705, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 11:02:33', '0', '2026-06-11 11:02:33', '2026-06-11 11:02:33', 0);
INSERT INTO `sys_log` VALUES (706, 1, 'store_bj_cy', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-11 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"日常正常补货\",\"items\":[{\"productId\":1,\"quantity\":100,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-11 11:03:03', '0', '2026-06-11 11:03:03', '2026-06-11 11:03:03', 0);
INSERT INTO `sys_log` VALUES (707, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 11:03:29', '0', '2026-06-11 11:03:29', '2026-06-11 11:03:29', 0);
INSERT INTO `sys_log` VALUES (708, 2, 'store_bj_hd', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-11 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"日常正常采购\",\"items\":[{\"productId\":1,\"quantity\":300,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-11 11:03:57', '0', '2026-06-11 11:03:57', '2026-06-11 11:03:57', 0);
INSERT INTO `sys_log` VALUES (709, 1, 'store_bj_cy', '审核', '审核要货单 | 参数: {\"id\":57,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'store', '2026-06-11 11:04:10', '0', '2026-06-11 11:04:10', '2026-06-11 11:04:10', 0);
INSERT INTO `sys_log` VALUES (710, 1, 'store_bj_cy', '审核', '审核要货单 | 参数: {\"id\":58,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'store', '2026-06-11 11:04:13', '0', '2026-06-11 11:04:13', '2026-06-11 11:04:13', 0);
INSERT INTO `sys_log` VALUES (711, 1, 'store_bj_cy', '新增', '自动创建询价单 | 参数: {\"productIds\":[1],\"deadline\":\"2026-06-24 16:00:00\",\"validDays\":7,\"supplyRequirement\":\"保证商品质量\"}', '询价管理', NULL, '0:0:0:0:0:0:0:1', 'store', '2026-06-11 11:04:35', '0', '2026-06-11 11:04:35', '2026-06-11 11:04:35', 0);
INSERT INTO `sys_log` VALUES (712, 1, 'supp_xinyuan', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_xinyuan\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-11 11:05:37', '0', '2026-06-11 11:05:37', '2026-06-11 11:05:37', 0);
INSERT INTO `sys_log` VALUES (713, 1, 'supp_xinyuan', '提交报价', '供应商提交报价，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":62,\"supplyCycle\":\"T+2\",\"deliveryMode\":\"LOGISTICS\",\"afterSaleDesc\":\"保证商品质量\",\"items\":[{\"inquiryItemId\":113,\"productId\":1,\"productName\":\"农夫山泉矿泉水\",\"productCode\":\"P0001\",\"specification\":\"550ml*24瓶\",\"unit\":\"BOX\",\"unitPrice\":60,\"quantity\":400,\"maxSupplyQuantity\":1000,\"warranty\":\"NONE\",\"remark\":null,\"productImage\":[],\"productVideo\":[]}]}', '供应商报价', NULL, '127.0.0.1', 'supplier', '2026-06-11 11:06:07', '0', '2026-06-11 11:06:07', '2026-06-11 11:06:07', 0);
INSERT INTO `sys_log` VALUES (714, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 11:06:14', '0', '2026-06-11 11:06:14', '2026-06-11 11:06:14', 0);
INSERT INTO `sys_log` VALUES (715, 1, 'admin', '下单', '择优下单，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":62}', '采购管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 11:06:26', '0', '2026-06-11 11:06:26', '2026-06-11 11:06:26', 0);
INSERT INTO `sys_log` VALUES (716, 1, 'admin', '配货', '供应商配货完成登记，订单ID: #{#id} | 参数: 28, {\"remark\":null}', '供应商履约', NULL, '127.0.0.1', 'admin', '2026-06-11 11:07:04', '0', '2026-06-11 11:07:04', '2026-06-11 11:07:04', 0);
INSERT INTO `sys_log` VALUES (717, 1, 'admin', '发货', '供应商发货登记，订单ID: #{#id} | 参数: 28, {\"shipDetails\":[{\"storeId\":1,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"},{\"storeId\":2,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"}]}', '供应商履约', NULL, '127.0.0.1', 'admin', '2026-06-11 11:07:25', '0', '2026-06-11 11:07:25', '2026-06-11 11:07:25', 0);
INSERT INTO `sys_log` VALUES (718, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 11:12:03', '0', '2026-06-11 11:12:03', '2026-06-11 11:12:03', 0);
INSERT INTO `sys_log` VALUES (719, 1, 'store_bj_cy', '新增', '门店提交异常工单，订单ID: #{#orderId} | 参数: 28, {\"abnormalType\":\"QUALITY_ISSUE\",\"description\":\"质量品质太差\",\"evidenceImages\":null,\"evidenceFiles\":null}', '门店异常', NULL, '127.0.0.1', 'store', '2026-06-11 11:12:31', '0', '2026-06-11 11:12:31', '2026-06-11 11:12:31', 0);
INSERT INTO `sys_log` VALUES (720, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 11:28:20', '0', '2026-06-11 11:28:20', '2026-06-11 11:28:20', 0);
INSERT INTO `sys_log` VALUES (721, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 11:28:50', '0', '2026-06-11 11:28:50', '2026-06-11 11:28:50', 0);
INSERT INTO `sys_log` VALUES (722, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 11:40:35', '0', '2026-06-11 11:40:35', '2026-06-11 11:40:35', 0);
INSERT INTO `sys_log` VALUES (723, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 11:49:02', '0', '2026-06-11 11:49:02', '2026-06-11 11:49:02', 0);
INSERT INTO `sys_log` VALUES (724, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 12:24:56', '0', '2026-06-11 12:24:56', '2026-06-11 12:24:56', 0);
INSERT INTO `sys_log` VALUES (725, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 12:35:38', '0', '2026-06-11 12:35:38', '2026-06-11 12:35:38', 0);
INSERT INTO `sys_log` VALUES (726, 2, 'store_bj_hd', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-11 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"正常补采\",\"items\":[{\"productId\":2,\"quantity\":100,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-11 12:36:50', '0', '2026-06-11 12:36:50', '2026-06-11 12:36:50', 0);
INSERT INTO `sys_log` VALUES (727, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 12:37:12', '0', '2026-06-11 12:37:12', '2026-06-11 12:37:12', 0);
INSERT INTO `sys_log` VALUES (728, 1, 'store_bj_cy', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-11 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"正常补采\",\"items\":[{\"productId\":2,\"quantity\":100,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-11 12:37:35', '0', '2026-06-11 12:37:35', '2026-06-11 12:37:35', 0);
INSERT INTO `sys_log` VALUES (729, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 12:37:44', '0', '2026-06-11 12:37:44', '2026-06-11 12:37:44', 0);
INSERT INTO `sys_log` VALUES (730, 1, 'admin', '审核', '审核要货单 | 参数: {\"id\":60,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 12:37:50', '0', '2026-06-11 12:37:50', '2026-06-11 12:37:50', 0);
INSERT INTO `sys_log` VALUES (731, 1, 'admin', '审核', '审核要货单 | 参数: {\"id\":59,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 12:37:52', '0', '2026-06-11 12:37:52', '2026-06-11 12:37:52', 0);
INSERT INTO `sys_log` VALUES (732, 1, 'admin', '新增', '自动创建询价单 | 参数: {\"productIds\":[2],\"deadline\":\"2026-06-30 00:00:00\",\"validDays\":7,\"supplyRequirement\":\"保证商品质量\"}', '询价管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 12:38:17', '0', '2026-06-11 12:38:17', '2026-06-11 12:38:17', 0);
INSERT INTO `sys_log` VALUES (733, 1, 'supp_xinyuan', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_xinyuan\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-11 12:38:46', '0', '2026-06-11 12:38:46', '2026-06-11 12:38:46', 0);
INSERT INTO `sys_log` VALUES (734, 1, 'supp_xinyuan', '提交报价', '供应商提交报价，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":63,\"supplyCycle\":\"T+3\",\"deliveryMode\":\"LOGISTICS\",\"afterSaleDesc\":\"保证商品质量\",\"items\":[{\"inquiryItemId\":114,\"productId\":2,\"productName\":\"可口可乐\",\"productCode\":\"P0002\",\"specification\":\"330ml*24罐\",\"unit\":\"BOX\",\"unitPrice\":150,\"quantity\":200,\"maxSupplyQuantity\":500,\"warranty\":\"DAYS_15\",\"remark\":null,\"productImage\":[],\"productVideo\":[]}]}', '供应商报价', NULL, '127.0.0.1', 'supplier', '2026-06-11 12:39:13', '0', '2026-06-11 12:39:13', '2026-06-11 12:39:13', 0);
INSERT INTO `sys_log` VALUES (735, 1, 'supp_xinyuan', '下单', '择优下单，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":63}', '采购管理', NULL, '0:0:0:0:0:0:0:1', 'supplier', '2026-06-11 12:39:29', '0', '2026-06-11 12:39:29', '2026-06-11 12:39:29', 0);
INSERT INTO `sys_log` VALUES (736, 1, 'supp_xinyuan', '配货', '供应商配货完成登记，订单ID: #{#id} | 参数: 29, {\"remark\":null}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-11 12:39:50', '0', '2026-06-11 12:39:50', '2026-06-11 12:39:50', 0);
INSERT INTO `sys_log` VALUES (737, 1, 'supp_xinyuan', '发货', '供应商发货登记，订单ID: #{#id} | 参数: 29, {\"shipDetails\":[{\"storeId\":1,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"},{\"storeId\":2,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"}]}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-11 12:40:10', '0', '2026-06-11 12:40:10', '2026-06-11 12:40:10', 0);
INSERT INTO `sys_log` VALUES (738, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 12:40:35', '0', '2026-06-11 12:40:35', '2026-06-11 12:40:35', 0);
INSERT INTO `sys_log` VALUES (739, 2, 'store_bj_hd', '新增', '门店提交异常工单，订单ID: #{#orderId} | 参数: 29, {\"abnormalType\":\"QUALITY_ISSUE\",\"description\":\"商品品质不行\",\"evidenceImages\":null,\"evidenceFiles\":null}', '门店异常', NULL, '127.0.0.1', 'store', '2026-06-11 12:41:03', '0', '2026-06-11 12:41:03', '2026-06-11 12:41:03', 0);
INSERT INTO `sys_log` VALUES (740, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 12:43:05', '0', '2026-06-11 12:43:05', '2026-06-11 12:43:05', 0);
INSERT INTO `sys_log` VALUES (741, 1, 'store_bj_cy', '确认收货', '确认收货，订单ID: #{#id} | 参数: 29, {\"items\":[{\"orderItemId\":67,\"receivedQuantity\":100,\"qualityStatus\":\"QUALIFIED\"}],\"remark\":\"\"}', '门店收货', NULL, '127.0.0.1', 'store', '2026-06-11 12:43:18', '1', '2026-06-11 12:43:18', '2026-06-11 12:43:18', 0);
INSERT INTO `sys_log` VALUES (742, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 12:46:02', '0', '2026-06-11 12:46:02', '2026-06-11 12:46:02', 0);
INSERT INTO `sys_log` VALUES (743, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 12:47:37', '0', '2026-06-11 12:47:37', '2026-06-11 12:47:37', 0);
INSERT INTO `sys_log` VALUES (744, 1, 'store_bj_cy', '确认收货', '确认收货，订单ID: #{#id} | 参数: 29, {\"items\":[{\"orderItemId\":67,\"receivedQuantity\":100,\"qualityStatus\":\"QUALIFIED\"}],\"remark\":\"\"}', '门店收货', NULL, '127.0.0.1', 'store', '2026-06-11 12:47:44', '0', '2026-06-11 12:47:44', '2026-06-11 12:47:44', 0);
INSERT INTO `sys_log` VALUES (745, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 16:20:36', '0', '2026-06-11 16:20:36', '2026-06-11 16:20:36', 0);
INSERT INTO `sys_log` VALUES (746, 1, 'store_bj_cy', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-11 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"正常补货\",\"items\":[{\"productId\":3,\"quantity\":100,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-11 16:23:10', '0', '2026-06-11 16:23:10', '2026-06-11 16:23:10', 0);
INSERT INTO `sys_log` VALUES (747, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 16:24:07', '0', '2026-06-11 16:24:07', '2026-06-11 16:24:07', 0);
INSERT INTO `sys_log` VALUES (748, 2, 'store_bj_hd', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-11 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"日常正常补货\",\"items\":[{\"productId\":3,\"quantity\":200,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-11 16:25:56', '0', '2026-06-11 16:25:56', '2026-06-11 16:25:56', 0);
INSERT INTO `sys_log` VALUES (749, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 16:26:25', '0', '2026-06-11 16:26:25', '2026-06-11 16:26:25', 0);
INSERT INTO `sys_log` VALUES (750, 1, 'admin', '审核', '审核要货单 | 参数: {\"id\":62,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 16:26:30', '0', '2026-06-11 16:26:30', '2026-06-11 16:26:30', 0);
INSERT INTO `sys_log` VALUES (751, 1, 'admin', '审核', '审核要货单 | 参数: {\"id\":61,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 16:26:32', '0', '2026-06-11 16:26:32', '2026-06-11 16:26:32', 0);
INSERT INTO `sys_log` VALUES (752, 1, 'admin', '新增', '自动创建询价单 | 参数: {\"productIds\":[3],\"deadline\":\"2026-06-30 17:00:00\",\"validDays\":7,\"supplyRequirement\":\"保证商品品质\"}', '询价管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 16:31:22', '0', '2026-06-11 16:31:22', '2026-06-11 16:31:22', 0);
INSERT INTO `sys_log` VALUES (753, 1, 'supp_xinyuan', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_xinyuan\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-11 16:32:05', '0', '2026-06-11 16:32:05', '2026-06-11 16:32:05', 0);
INSERT INTO `sys_log` VALUES (754, 1, 'supp_xinyuan', '提交报价', '供应商提交报价，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":64,\"supplyCycle\":\"T+2\",\"deliveryMode\":\"LOGISTICS\",\"afterSaleDesc\":\"保证商品品质\",\"items\":[{\"inquiryItemId\":115,\"productId\":3,\"productName\":\"乐事薯片原味\",\"productCode\":\"P0003\",\"specification\":\"75g*12包\",\"unit\":\"BOX\",\"unitPrice\":200,\"quantity\":300,\"maxSupplyQuantity\":1000,\"warranty\":\"DAYS_15\",\"remark\":null,\"productImage\":[],\"productVideo\":[]}]}', '供应商报价', NULL, '127.0.0.1', 'supplier', '2026-06-11 16:33:05', '0', '2026-06-11 16:33:05', '2026-06-11 16:33:05', 0);
INSERT INTO `sys_log` VALUES (755, 1, 'supp_xinyuan', '下单', '择优下单，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":64}', '采购管理', NULL, '0:0:0:0:0:0:0:1', 'supplier', '2026-06-11 16:33:24', '0', '2026-06-11 16:33:24', '2026-06-11 16:33:24', 0);
INSERT INTO `sys_log` VALUES (756, 1, 'supp_xinyuan', '配货', '供应商配货完成登记，订单ID: #{#id} | 参数: 30, {\"remark\":null}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-11 16:33:30', '0', '2026-06-11 16:33:30', '2026-06-11 16:33:30', 0);
INSERT INTO `sys_log` VALUES (757, 1, 'supp_xinyuan', '发货', '供应商发货登记，订单ID: #{#id} | 参数: 30, {\"shipDetails\":[{\"storeId\":1,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"},{\"storeId\":2,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"}]}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-11 16:33:48', '0', '2026-06-11 16:33:48', '2026-06-11 16:33:48', 0);
INSERT INTO `sys_log` VALUES (758, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 16:34:24', '0', '2026-06-11 16:34:24', '2026-06-11 16:34:24', 0);
INSERT INTO `sys_log` VALUES (759, 1, 'store_bj_cy', '新增', '门店提交异常工单，订单ID: #{#orderId} | 参数: 30, {\"abnormalType\":\"QUALITY_ISSUE\",\"description\":\"质量品质不过关\",\"evidenceImages\":null,\"evidenceFiles\":null}', '门店异常', NULL, '127.0.0.1', 'store', '2026-06-11 16:34:49', '0', '2026-06-11 16:34:49', '2026-06-11 16:34:49', 0);
INSERT INTO `sys_log` VALUES (760, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 17:50:17', '0', '2026-06-11 17:50:17', '2026-06-11 17:50:17', 0);
INSERT INTO `sys_log` VALUES (761, 1, 'store_bj_cy', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-11 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"正常补货\",\"items\":[{\"productId\":2,\"quantity\":200,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-11 17:50:50', '0', '2026-06-11 17:50:50', '2026-06-11 17:50:50', 0);
INSERT INTO `sys_log` VALUES (762, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 17:52:15', '0', '2026-06-11 17:52:15', '2026-06-11 17:52:15', 0);
INSERT INTO `sys_log` VALUES (763, 2, 'store_bj_hd', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-11 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"正常采购补货\",\"items\":[{\"productId\":2,\"quantity\":300,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-11 17:52:41', '0', '2026-06-11 17:52:41', '2026-06-11 17:52:41', 0);
INSERT INTO `sys_log` VALUES (764, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 17:52:50', '0', '2026-06-11 17:52:50', '2026-06-11 17:52:50', 0);
INSERT INTO `sys_log` VALUES (765, 1, 'admin', '审核', '审核要货单 | 参数: {\"id\":63,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 17:52:55', '0', '2026-06-11 17:52:55', '2026-06-11 17:52:55', 0);
INSERT INTO `sys_log` VALUES (766, 1, 'admin', '审核', '审核要货单 | 参数: {\"id\":64,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 17:52:58', '0', '2026-06-11 17:52:58', '2026-06-11 17:52:58', 0);
INSERT INTO `sys_log` VALUES (767, 1, 'admin', '新增', '自动创建询价单 | 参数: {\"productIds\":[2],\"deadline\":\"2026-06-30 18:00:00\",\"validDays\":7,\"supplyRequirement\":\"\"}', '询价管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 17:53:18', '0', '2026-06-11 17:53:18', '2026-06-11 17:53:18', 0);
INSERT INTO `sys_log` VALUES (768, 1, 'supp_xinyuan', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_xinyuan\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-11 17:54:20', '0', '2026-06-11 17:54:20', '2026-06-11 17:54:20', 0);
INSERT INTO `sys_log` VALUES (769, 1, 'supp_xinyuan', '提交报价', '供应商提交报价，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":65,\"supplyCycle\":\"T+2\",\"deliveryMode\":\"LOGISTICS\",\"afterSaleDesc\":\"\",\"items\":[{\"inquiryItemId\":116,\"productId\":2,\"productName\":\"可口可乐\",\"productCode\":\"P0002\",\"specification\":\"330ml*24罐\",\"unit\":\"BOX\",\"unitPrice\":150,\"quantity\":500,\"maxSupplyQuantity\":1000,\"warranty\":\"NONE\",\"remark\":null,\"productImage\":[],\"productVideo\":[]}]}', '供应商报价', NULL, '127.0.0.1', 'supplier', '2026-06-11 17:55:17', '0', '2026-06-11 17:55:17', '2026-06-11 17:55:17', 0);
INSERT INTO `sys_log` VALUES (770, 1, 'supp_xinyuan', '下单', '择优下单，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":65}', '采购管理', NULL, '0:0:0:0:0:0:0:1', 'supplier', '2026-06-11 17:55:43', '0', '2026-06-11 17:55:43', '2026-06-11 17:55:43', 0);
INSERT INTO `sys_log` VALUES (771, 1, 'supp_xinyuan', '配货', '供应商配货完成登记，订单ID: #{#id} | 参数: 31, {\"remark\":null}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-11 17:55:52', '0', '2026-06-11 17:55:52', '2026-06-11 17:55:52', 0);
INSERT INTO `sys_log` VALUES (772, 1, 'supp_xinyuan', '发货', '供应商发货登记，订单ID: #{#id} | 参数: 31, {\"shipDetails\":[{\"storeId\":1,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"},{\"storeId\":2,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"}]}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-11 17:56:10', '0', '2026-06-11 17:56:10', '2026-06-11 17:56:10', 0);
INSERT INTO `sys_log` VALUES (773, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 17:56:34', '0', '2026-06-11 17:56:34', '2026-06-11 17:56:34', 0);
INSERT INTO `sys_log` VALUES (774, 1, 'store_bj_cy', '新增', '门店提交异常工单，订单ID: #{#orderId} | 参数: 31, {\"abnormalType\":\"QUALITY_ISSUE\",\"description\":\"质量存在差异\",\"evidenceImages\":null,\"evidenceFiles\":null}', '门店异常', NULL, '127.0.0.1', 'store', '2026-06-11 17:59:39', '0', '2026-06-11 17:59:39', '2026-06-11 17:59:39', 0);
INSERT INTO `sys_log` VALUES (775, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-11 18:01:23', '0', '2026-06-11 18:01:23', '2026-06-11 18:01:23', 0);
INSERT INTO `sys_log` VALUES (776, 2, 'store_bj_hd', '确认收货', '确认收货，订单ID: #{#id} | 参数: 31, {\"items\":[{\"orderItemId\":72,\"receivedQuantity\":300,\"qualityStatus\":\"QUALIFIED\"}],\"remark\":\"\"}', '门店收货', NULL, '127.0.0.1', 'store', '2026-06-11 18:01:40', '0', '2026-06-11 18:01:40', '2026-06-11 18:01:40', 0);
INSERT INTO `sys_log` VALUES (777, 1, 'store_bj_cy', '新增', '新增字典分类: #{#vo.categoryName} | 参数: {\"categoryCode\":\"picking_status\",\"categoryName\":\"配货状态\",\"description\":\"\",\"sortOrder\":0,\"status\":null}', '系统', NULL, '0:0:0:0:0:0:0:1', 'store', '2026-06-11 18:09:01', '0', '2026-06-11 18:09:01', '2026-06-11 18:09:01', 0);
INSERT INTO `sys_log` VALUES (778, 1, 'store_bj_cy', '新增', '新增字典项: #{#vo.itemLabel} | 参数: {\"categoryCode\":\"picking_status\",\"label\":\"待收货\",\"value\":\"0\",\"itemCode\":\"0\",\"sortOrder\":1,\"status\":\"0\",\"remark\":\"\"}', '系统', NULL, '0:0:0:0:0:0:0:1', 'store', '2026-06-11 18:09:28', '0', '2026-06-11 18:09:28', '2026-06-11 18:09:28', 0);
INSERT INTO `sys_log` VALUES (779, 1, 'store_bj_cy', '新增', '新增字典项: #{#vo.itemLabel} | 参数: {\"categoryCode\":\"picking_status\",\"label\":\"已收货\",\"value\":\"1\",\"itemCode\":\"1\",\"sortOrder\":2,\"status\":\"0\",\"remark\":\"\"}', '系统', NULL, '0:0:0:0:0:0:0:1', 'store', '2026-06-11 18:09:38', '0', '2026-06-11 18:09:38', '2026-06-11 18:09:38', 0);
INSERT INTO `sys_log` VALUES (780, 1, 'store_bj_cy', '新增', '新增字典项: #{#vo.itemLabel} | 参数: {\"categoryCode\":\"picking_status\",\"label\":\"部分收货\",\"value\":\"2\",\"itemCode\":\"2\",\"sortOrder\":3,\"status\":\"0\",\"remark\":\"\"}', '系统', NULL, '0:0:0:0:0:0:0:1', 'store', '2026-06-11 18:09:54', '0', '2026-06-11 18:09:54', '2026-06-11 18:09:54', 0);
INSERT INTO `sys_log` VALUES (781, 1, 'store_bj_cy', '新增', '新增字典项: #{#vo.itemLabel} | 参数: {\"categoryCode\":\"picking_status\",\"label\":\"异常\",\"value\":\"3\",\"itemCode\":\"3\",\"sortOrder\":4,\"status\":\"0\",\"remark\":\"\"}', '系统', NULL, '0:0:0:0:0:0:0:1', 'store', '2026-06-11 18:10:07', '0', '2026-06-11 18:10:07', '2026-06-11 18:10:07', 0);
INSERT INTO `sys_log` VALUES (782, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 18:12:47', '0', '2026-06-11 18:12:47', '2026-06-11 18:12:47', 0);
INSERT INTO `sys_log` VALUES (783, 1, 'admin', '处理', '管理员处理异常，异常ID: #{#abnormalId} | 参数: 12, {\"handleMethod\":0,\"refundAmount\":null,\"compensationAmount\":null,\"adminRemark\":\"已沟通解决\"}', '异常管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 18:23:00', '0', '2026-06-11 18:23:00', '2026-06-11 18:23:00', 0);
INSERT INTO `sys_log` VALUES (784, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-11 18:48:37', '0', '2026-06-11 18:48:37', '2026-06-11 18:48:37', 0);
INSERT INTO `sys_log` VALUES (785, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-12 09:07:43', '0', '2026-06-12 09:07:43', '2026-06-12 09:07:43', 0);
INSERT INTO `sys_log` VALUES (786, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-12 09:12:37', '0', '2026-06-12 09:12:37', '2026-06-12 09:12:37', 0);
INSERT INTO `sys_log` VALUES (787, 1, 'store_bj_cy', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-12 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"日常正常补货\",\"items\":[{\"productId\":3,\"quantity\":200,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-12 09:13:10', '0', '2026-06-12 09:13:10', '2026-06-12 09:13:10', 0);
INSERT INTO `sys_log` VALUES (788, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-12 09:13:36', '0', '2026-06-12 09:13:36', '2026-06-12 09:13:36', 0);
INSERT INTO `sys_log` VALUES (789, 2, 'store_bj_hd', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-12 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"日常正常补货\",\"items\":[{\"productId\":3,\"quantity\":200,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-12 09:14:06', '0', '2026-06-12 09:14:06', '2026-06-12 09:14:06', 0);
INSERT INTO `sys_log` VALUES (790, 1, 'store_bj_cy', '审核', '审核要货单 | 参数: {\"id\":65,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'store', '2026-06-12 09:14:18', '0', '2026-06-12 09:14:18', '2026-06-12 09:14:18', 0);
INSERT INTO `sys_log` VALUES (791, 1, 'store_bj_cy', '审核', '审核要货单 | 参数: {\"id\":66,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'store', '2026-06-12 09:14:20', '0', '2026-06-12 09:14:20', '2026-06-12 09:14:20', 0);
INSERT INTO `sys_log` VALUES (792, 1, 'supp_xinyuan', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_xinyuan\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-12 09:14:42', '0', '2026-06-12 09:14:42', '2026-06-12 09:14:42', 0);
INSERT INTO `sys_log` VALUES (793, 1, 'supp_xinyuan', '新增', '自动创建询价单 | 参数: {\"productIds\":[3],\"deadline\":\"2026-06-30 23:00:00\",\"validDays\":7,\"supplyRequirement\":\"保证供货质量\"}', '询价管理', NULL, '0:0:0:0:0:0:0:1', 'supplier', '2026-06-12 09:15:47', '0', '2026-06-12 09:15:47', '2026-06-12 09:15:47', 0);
INSERT INTO `sys_log` VALUES (794, 1, 'supp_xinyuan', '提交报价', '供应商提交报价，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":66,\"supplyCycle\":\"T+3\",\"deliveryMode\":\"LOGISTICS\",\"afterSaleDesc\":\"保证供货质量\",\"items\":[{\"inquiryItemId\":117,\"productId\":3,\"productName\":\"乐事薯片原味\",\"productCode\":\"P0003\",\"specification\":\"75g*12包\",\"unit\":\"BOX\",\"unitPrice\":100,\"quantity\":400,\"maxSupplyQuantity\":1000,\"warranty\":\"NONE\",\"remark\":null,\"productImage\":[],\"productVideo\":[]}]}', '供应商报价', NULL, '127.0.0.1', 'supplier', '2026-06-12 09:16:18', '0', '2026-06-12 09:16:18', '2026-06-12 09:16:18', 0);
INSERT INTO `sys_log` VALUES (795, 1, 'supp_xinyuan', '下单', '择优下单，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":66}', '采购管理', NULL, '0:0:0:0:0:0:0:1', 'supplier', '2026-06-12 09:16:47', '0', '2026-06-12 09:16:47', '2026-06-12 09:16:47', 0);
INSERT INTO `sys_log` VALUES (796, 1, 'supp_xinyuan', '配货', '供应商配货完成登记，订单ID: #{#id} | 参数: 32, {\"remark\":null}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-12 09:16:53', '0', '2026-06-12 09:16:53', '2026-06-12 09:16:53', 0);
INSERT INTO `sys_log` VALUES (797, 1, 'supp_xinyuan', '发货', '供应商发货登记，订单ID: #{#id} | 参数: 32, {\"shipDetails\":[{\"storeId\":1,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"},{\"storeId\":2,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"}]}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-12 09:17:07', '0', '2026-06-12 09:17:07', '2026-06-12 09:17:07', 0);
INSERT INTO `sys_log` VALUES (798, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-12 09:17:37', '0', '2026-06-12 09:17:37', '2026-06-12 09:17:37', 0);
INSERT INTO `sys_log` VALUES (799, 1, 'store_bj_cy', '新增', '门店提交异常工单，订单ID: #{#orderId} | 参数: 32, {\"abnormalType\":\"QUALITY_ISSUE\",\"description\":\"质量太差\",\"evidenceImages\":null,\"evidenceFiles\":null}', '门店异常', NULL, '127.0.0.1', 'store', '2026-06-12 09:18:00', '0', '2026-06-12 09:18:00', '2026-06-12 09:18:00', 0);
INSERT INTO `sys_log` VALUES (800, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-12 09:24:45', '0', '2026-06-12 09:24:45', '2026-06-12 09:24:45', 0);
INSERT INTO `sys_log` VALUES (801, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-12 09:32:06', '0', '2026-06-12 09:32:06', '2026-06-12 09:32:06', 0);
INSERT INTO `sys_log` VALUES (802, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-12 09:32:52', '0', '2026-06-12 09:32:52', '2026-06-12 09:32:52', 0);
INSERT INTO `sys_log` VALUES (803, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-12 09:33:58', '0', '2026-06-12 09:33:58', '2026-06-12 09:33:58', 0);
INSERT INTO `sys_log` VALUES (804, 1, 'supp_xinyuan', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_xinyuan\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-12 09:34:34', '0', '2026-06-12 09:34:34', '2026-06-12 09:34:34', 0);
INSERT INTO `sys_log` VALUES (805, 1, 'supp_xinyuan', '响应', '供应商响应异常，异常ID: #{#abnormalId} | 参数: 13, {\"response\":\"赔偿20000元\"}', '供应商异常', NULL, '127.0.0.1', 'supplier', '2026-06-12 09:42:27', '0', '2026-06-12 09:42:27', '2026-06-12 09:42:27', 0);
INSERT INTO `sys_log` VALUES (806, 1, 'supp_xinyuan', '处理', '管理员处理异常，异常ID: #{#abnormalId} | 参数: 13, {\"handleMethod\":4,\"refundAmount\":null,\"compensationAmount\":2000,\"adminRemark\":\"供应商赔偿客户2000元\"}', '异常管理', NULL, '0:0:0:0:0:0:0:1', 'supplier', '2026-06-12 09:43:22', '0', '2026-06-12 09:43:22', '2026-06-12 09:43:22', 0);
INSERT INTO `sys_log` VALUES (807, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-12 09:56:38', '0', '2026-06-12 09:56:38', '2026-06-12 09:56:38', 0);
INSERT INTO `sys_log` VALUES (808, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-12 10:13:41', '0', '2026-06-12 10:13:41', '2026-06-12 10:13:41', 0);
INSERT INTO `sys_log` VALUES (809, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-12 10:14:20', '0', '2026-06-12 10:14:20', '2026-06-12 10:14:20', 0);
INSERT INTO `sys_log` VALUES (810, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-12 10:23:49', '0', '2026-06-12 10:23:49', '2026-06-12 10:23:49', 0);
INSERT INTO `sys_log` VALUES (811, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-12 10:26:49', '0', '2026-06-12 10:26:49', '2026-06-12 10:26:49', 0);
INSERT INTO `sys_log` VALUES (812, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-12 10:27:24', '0', '2026-06-12 10:27:24', '2026-06-12 10:27:24', 0);
INSERT INTO `sys_log` VALUES (813, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-12 10:30:31', '0', '2026-06-12 10:30:31', '2026-06-12 10:30:31', 0);
INSERT INTO `sys_log` VALUES (814, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-12 10:34:43', '0', '2026-06-12 10:34:43', '2026-06-12 10:34:43', 0);
INSERT INTO `sys_log` VALUES (815, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-12 10:35:37', '0', '2026-06-12 10:35:37', '2026-06-12 10:35:37', 0);
INSERT INTO `sys_log` VALUES (816, 1, 'store_bj_cy', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-12 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"正常补货\",\"items\":[{\"productId\":2,\"quantity\":100,\"remark\":null},{\"productId\":3,\"quantity\":100,\"remark\":null},{\"productId\":4,\"quantity\":200,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-12 10:36:10', '0', '2026-06-12 10:36:10', '2026-06-12 10:36:10', 0);
INSERT INTO `sys_log` VALUES (817, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-12 10:36:30', '0', '2026-06-12 10:36:30', '2026-06-12 10:36:30', 0);
INSERT INTO `sys_log` VALUES (818, 2, 'store_bj_hd', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-12 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"日常补货\",\"items\":[{\"productId\":2,\"quantity\":200,\"remark\":null},{\"productId\":3,\"quantity\":300,\"remark\":null},{\"productId\":4,\"quantity\":100,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-12 10:37:06', '0', '2026-06-12 10:37:06', '2026-06-12 10:37:06', 0);
INSERT INTO `sys_log` VALUES (819, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-12 10:48:49', '0', '2026-06-12 10:48:49', '2026-06-12 10:48:49', 0);
INSERT INTO `sys_log` VALUES (820, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-12 10:54:24', '0', '2026-06-12 10:54:24', '2026-06-12 10:54:24', 0);
INSERT INTO `sys_log` VALUES (821, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-12 10:58:47', '0', '2026-06-12 10:58:47', '2026-06-12 10:58:47', 0);
INSERT INTO `sys_log` VALUES (822, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-12 11:08:28', '0', '2026-06-12 11:08:28', '2026-06-12 11:08:28', 0);
INSERT INTO `sys_log` VALUES (823, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-12 11:11:00', '0', '2026-06-12 11:11:00', '2026-06-12 11:11:00', 0);
INSERT INTO `sys_log` VALUES (824, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-12 11:20:53', '0', '2026-06-12 11:20:53', '2026-06-12 11:20:53', 0);
INSERT INTO `sys_log` VALUES (825, 1, 'supp_xinyuan', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_xinyuan\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-12 11:23:45', '0', '2026-06-12 11:23:45', '2026-06-12 11:23:45', 0);
INSERT INTO `sys_log` VALUES (826, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-12 11:24:57', '0', '2026-06-12 11:24:57', '2026-06-12 11:24:57', 0);
INSERT INTO `sys_log` VALUES (827, 1, 'supp_xinyuan', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_xinyuan\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-12 11:25:36', '0', '2026-06-12 11:25:36', '2026-06-12 11:25:36', 0);
INSERT INTO `sys_log` VALUES (828, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-12 11:33:21', '0', '2026-06-12 11:33:21', '2026-06-12 11:33:21', 0);
INSERT INTO `sys_log` VALUES (829, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-12 12:16:26', '0', '2026-06-12 12:16:26', '2026-06-12 12:16:26', 0);
INSERT INTO `sys_log` VALUES (830, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-12 12:16:39', '0', '2026-06-12 12:16:39', '2026-06-12 12:16:39', 0);
INSERT INTO `sys_log` VALUES (831, 1, 'admin', '审核', '审核要货单 | 参数: {\"id\":67,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-12 12:16:46', '0', '2026-06-12 12:16:46', '2026-06-12 12:16:46', 0);
INSERT INTO `sys_log` VALUES (832, 1, 'admin', '审核', '审核要货单 | 参数: {\"id\":68,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-12 12:16:49', '0', '2026-06-12 12:16:49', '2026-06-12 12:16:49', 0);
INSERT INTO `sys_log` VALUES (833, 1, 'admin', '新增', '自动创建询价单 | 参数: {\"productIds\":[2,3,4],\"deadline\":\"2026-06-30 23:00:00\",\"validDays\":7,\"supplyRequirement\":\"保证商品质量\"}', '询价管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-12 12:17:38', '0', '2026-06-12 12:17:38', '2026-06-12 12:17:38', 0);
INSERT INTO `sys_log` VALUES (834, 1, 'supp_xinyuan', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_xinyuan\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-12 12:18:08', '0', '2026-06-12 12:18:08', '2026-06-12 12:18:08', 0);
INSERT INTO `sys_log` VALUES (835, 5, 'supp_wangwang', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_wangwang\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-12 12:20:32', '0', '2026-06-12 12:20:32', '2026-06-12 12:20:32', 0);
INSERT INTO `sys_log` VALUES (836, 5, 'supp_wangwang', '提交报价', '供应商提交报价，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":67,\"supplyCycle\":\"T+1\",\"deliveryMode\":\"LOGISTICS\",\"afterSaleDesc\":\"保证商品质量\",\"items\":[{\"inquiryItemId\":119,\"productId\":3,\"productName\":\"乐事薯片原味\",\"productCode\":\"P0003\",\"specification\":\"75g*12包\",\"unit\":\"BOX\",\"unitPrice\":200,\"quantity\":400,\"maxSupplyQuantity\":500,\"warranty\":\"NONE\",\"remark\":null,\"productImage\":[],\"productVideo\":[]}]}', '供应商报价', NULL, '127.0.0.1', 'supplier', '2026-06-12 12:23:52', '0', '2026-06-12 12:23:52', '2026-06-12 12:23:52', 0);
INSERT INTO `sys_log` VALUES (837, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-12 12:25:19', '0', '2026-06-12 12:25:19', '2026-06-12 12:25:19', 0);
INSERT INTO `sys_log` VALUES (838, 1, 'store_bj_cy', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-12 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"日常补货\",\"items\":[{\"productId\":1,\"quantity\":300,\"remark\":null},{\"productId\":2,\"quantity\":200,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-12 12:25:44', '0', '2026-06-12 12:25:44', '2026-06-12 12:25:44', 0);
INSERT INTO `sys_log` VALUES (839, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-12 12:26:09', '0', '2026-06-12 12:26:09', '2026-06-12 12:26:09', 0);
INSERT INTO `sys_log` VALUES (840, 2, 'store_bj_hd', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-12 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"日常补货\",\"items\":[{\"productId\":1,\"quantity\":200,\"remark\":null},{\"productId\":2,\"quantity\":100,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-12 12:26:39', '0', '2026-06-12 12:26:39', '2026-06-12 12:26:39', 0);
INSERT INTO `sys_log` VALUES (841, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-12 12:26:54', '0', '2026-06-12 12:26:54', '2026-06-12 12:26:54', 0);
INSERT INTO `sys_log` VALUES (842, 1, 'admin', '审核', '审核要货单 | 参数: {\"id\":69,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-12 12:27:05', '0', '2026-06-12 12:27:05', '2026-06-12 12:27:05', 0);
INSERT INTO `sys_log` VALUES (843, 1, 'admin', '审核', '审核要货单 | 参数: {\"id\":70,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-12 12:27:08', '0', '2026-06-12 12:27:08', '2026-06-12 12:27:08', 0);
INSERT INTO `sys_log` VALUES (844, 1, 'admin', '新增', '自动创建询价单 | 参数: {\"productIds\":[1,2],\"deadline\":\"2026-06-30 23:59:00\",\"validDays\":7,\"supplyRequirement\":\"保证商品质量\"}', '询价管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-12 12:27:45', '0', '2026-06-12 12:27:45', '2026-06-12 12:27:45', 0);
INSERT INTO `sys_log` VALUES (845, 1, 'supp_xinyuan', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_xinyuan\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-12 12:28:09', '0', '2026-06-12 12:28:09', '2026-06-12 12:28:09', 0);
INSERT INTO `sys_log` VALUES (846, 1, 'supp_xinyuan', '下单', '择优下单，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":68}', '采购管理', NULL, '0:0:0:0:0:0:0:1', 'supplier', '2026-06-12 12:30:20', '0', '2026-06-12 12:30:20', '2026-06-12 12:30:20', 0);
INSERT INTO `sys_log` VALUES (847, 1, 'supp_xinyuan', '下单', '择优下单，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":67}', '采购管理', NULL, '0:0:0:0:0:0:0:1', 'supplier', '2026-06-12 12:36:06', '0', '2026-06-12 12:36:06', '2026-06-12 12:36:06', 0);
INSERT INTO `sys_log` VALUES (848, 1, 'supp_xinyuan', '配货', '供应商配货完成登记，订单ID: #{#id} | 参数: 33, {\"remark\":null}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-12 12:40:58', '0', '2026-06-12 12:40:58', '2026-06-12 12:40:58', 0);
INSERT INTO `sys_log` VALUES (849, 1, 'supp_xinyuan', '发货', '供应商发货登记，订单ID: #{#id} | 参数: 33, {\"shipDetails\":[{\"storeId\":1,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"},{\"storeId\":2,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"}]}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-12 12:41:17', '0', '2026-06-12 12:41:17', '2026-06-12 12:41:17', 0);
INSERT INTO `sys_log` VALUES (850, 1, 'supp_xinyuan', '配货', '供应商配货完成登记，订单ID: #{#id} | 参数: 34, {\"remark\":null}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-12 12:41:28', '0', '2026-06-12 12:41:28', '2026-06-12 12:41:28', 0);
INSERT INTO `sys_log` VALUES (851, 1, 'supp_xinyuan', '发货', '供应商发货登记，订单ID: #{#id} | 参数: 34, {\"shipDetails\":[{\"storeId\":1,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"},{\"storeId\":2,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"}]}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-12 12:41:34', '0', '2026-06-12 12:41:34', '2026-06-12 12:41:34', 0);
INSERT INTO `sys_log` VALUES (852, 5, 'supp_wangwang', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_wangwang\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-12 12:42:19', '0', '2026-06-12 12:42:19', '2026-06-12 12:42:19', 0);
INSERT INTO `sys_log` VALUES (853, 5, 'supp_wangwang', '配货', '供应商配货完成登记，订单ID: #{#id} | 参数: 35, {\"remark\":null}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-12 12:42:31', '0', '2026-06-12 12:42:31', '2026-06-12 12:42:31', 0);
INSERT INTO `sys_log` VALUES (854, 5, 'supp_wangwang', '发货', '供应商发货登记，订单ID: #{#id} | 参数: 35, {\"shipDetails\":[{\"storeId\":1,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"},{\"storeId\":2,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"}]}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-12 12:42:48', '0', '2026-06-12 12:42:48', '2026-06-12 12:42:48', 0);
INSERT INTO `sys_log` VALUES (855, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-12 12:43:25', '0', '2026-06-12 12:43:25', '2026-06-12 12:43:25', 0);
INSERT INTO `sys_log` VALUES (856, 1, 'store_bj_cy', '确认收货', '确认收货，订单ID: #{#id} | 参数: 34, {\"items\":[{\"orderItemId\":79,\"receivedQuantity\":100,\"qualityStatus\":\"QUALIFIED\"},{\"orderItemId\":81,\"receivedQuantity\":200,\"qualityStatus\":\"QUALIFIED\"}],\"remark\":\"\"}', '门店收货', NULL, '127.0.0.1', 'store', '2026-06-12 12:43:30', '0', '2026-06-12 12:43:30', '2026-06-12 12:43:30', 0);
INSERT INTO `sys_log` VALUES (857, 1, 'store_bj_cy', '确认收货', '确认收货，订单ID: #{#id} | 参数: 35, {\"items\":[{\"orderItemId\":83,\"receivedQuantity\":100,\"qualityStatus\":\"QUALIFIED\"}],\"remark\":\"\"}', '门店收货', NULL, '127.0.0.1', 'store', '2026-06-12 12:43:34', '0', '2026-06-12 12:43:34', '2026-06-12 12:43:34', 0);
INSERT INTO `sys_log` VALUES (858, 1, 'store_bj_cy', '确认收货', '确认收货，订单ID: #{#id} | 参数: 33, {\"items\":[{\"orderItemId\":75,\"receivedQuantity\":300,\"qualityStatus\":\"QUALIFIED\"},{\"orderItemId\":77,\"receivedQuantity\":200,\"qualityStatus\":\"QUALIFIED\"}],\"remark\":\"\"}', '门店收货', NULL, '127.0.0.1', 'store', '2026-06-12 12:44:44', '0', '2026-06-12 12:44:44', '2026-06-12 12:44:44', 0);
INSERT INTO `sys_log` VALUES (859, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-12 12:45:10', '0', '2026-06-12 12:45:10', '2026-06-12 12:45:10', 0);
INSERT INTO `sys_log` VALUES (860, 2, 'store_bj_hd', '确认收货', '确认收货，订单ID: #{#id} | 参数: 34, {\"items\":[{\"orderItemId\":80,\"receivedQuantity\":200,\"qualityStatus\":\"QUALIFIED\"},{\"orderItemId\":82,\"receivedQuantity\":100,\"qualityStatus\":\"QUALIFIED\"}],\"remark\":\"\"}', '门店收货', NULL, '127.0.0.1', 'store', '2026-06-12 12:45:18', '0', '2026-06-12 12:45:18', '2026-06-12 12:45:18', 0);
INSERT INTO `sys_log` VALUES (861, 2, 'store_bj_hd', '确认收货', '确认收货，订单ID: #{#id} | 参数: 35, {\"items\":[{\"orderItemId\":84,\"receivedQuantity\":300,\"qualityStatus\":\"QUALIFIED\"}],\"remark\":\"\"}', '门店收货', NULL, '127.0.0.1', 'store', '2026-06-12 12:45:20', '0', '2026-06-12 12:45:20', '2026-06-12 12:45:20', 0);
INSERT INTO `sys_log` VALUES (862, 2, 'store_bj_hd', '确认收货', '确认收货，订单ID: #{#id} | 参数: 33, {\"items\":[{\"orderItemId\":76,\"receivedQuantity\":200,\"qualityStatus\":\"QUALIFIED\"},{\"orderItemId\":78,\"receivedQuantity\":100,\"qualityStatus\":\"QUALIFIED\"}],\"remark\":\"\"}', '门店收货', NULL, '127.0.0.1', 'store', '2026-06-12 12:45:26', '0', '2026-06-12 12:45:26', '2026-06-12 12:45:26', 0);
INSERT INTO `sys_log` VALUES (863, 2, 'store_bj_hd', '确认收货', '确认收货，订单ID: #{#id} | 参数: 32, {\"items\":[{\"orderItemId\":74,\"receivedQuantity\":200,\"qualityStatus\":\"QUALIFIED\"}],\"remark\":\"\"}', '门店收货', NULL, '127.0.0.1', 'store', '2026-06-12 12:45:39', '0', '2026-06-12 12:45:39', '2026-06-12 12:45:39', 0);
INSERT INTO `sys_log` VALUES (864, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-12 12:53:51', '0', '2026-06-12 12:53:51', '2026-06-12 12:53:51', 0);
INSERT INTO `sys_log` VALUES (865, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 09:11:51', '0', '2026-06-15 09:11:51', '2026-06-15 09:11:51', 0);
INSERT INTO `sys_log` VALUES (866, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 09:19:07', '0', '2026-06-15 09:19:07', '2026-06-15 09:19:07', 0);
INSERT INTO `sys_log` VALUES (867, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 09:45:37', '0', '2026-06-15 09:45:37', '2026-06-15 09:45:37', 0);
INSERT INTO `sys_log` VALUES (868, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 09:52:07', '0', '2026-06-15 09:52:07', '2026-06-15 09:52:07', 0);
INSERT INTO `sys_log` VALUES (869, 1, 'admin', '修改', '修改用户信息: #{#vo.username} | 参数: {\"id\":1,\"username\":null,\"realName\":\"超级管理员\",\"phone\":\"***\",\"email\":\"***\",\"roleId\":1,\"status\":\"0\"}', '用户管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 09:52:53', '0', '2026-06-15 09:52:53', '2026-06-15 09:52:53', 0);
INSERT INTO `sys_log` VALUES (870, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 09:58:30', '0', '2026-06-15 09:58:30', '2026-06-15 09:58:30', 0);
INSERT INTO `sys_log` VALUES (871, 1, 'admin', '修改密码', '修改密码 | 参数: {\"oldPassword\":\"***\",\"newPassword\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 10:01:19', '0', '2026-06-15 10:01:19', '2026-06-15 10:01:19', 0);
INSERT INTO `sys_log` VALUES (872, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 10:01:31', '0', '2026-06-15 10:01:31', '2026-06-15 10:01:31', 0);
INSERT INTO `sys_log` VALUES (873, 1, 'admin', '修改密码', '修改密码 | 参数: {\"oldPassword\":\"***\",\"newPassword\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 10:01:46', '0', '2026-06-15 10:01:46', '2026-06-15 10:01:46', 0);
INSERT INTO `sys_log` VALUES (874, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 10:01:58', '0', '2026-06-15 10:01:58', '2026-06-15 10:01:58', 0);
INSERT INTO `sys_log` VALUES (875, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 10:36:40', '0', '2026-06-15 10:36:40', '2026-06-15 10:36:40', 0);
INSERT INTO `sys_log` VALUES (876, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-15 14:10:35', '0', '2026-06-15 14:10:35', '2026-06-15 14:10:35', 0);
INSERT INTO `sys_log` VALUES (877, 1, 'store_bj_cy', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-15 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"日常正常补货\",\"items\":[{\"productId\":1,\"quantity\":100,\"remark\":null},{\"productId\":2,\"quantity\":50,\"remark\":null},{\"productId\":3,\"quantity\":200,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-15 14:11:24', '0', '2026-06-15 14:11:24', '2026-06-15 14:11:24', 0);
INSERT INTO `sys_log` VALUES (878, 1, 'store_bj_cy', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-06-18 00:00:00\",\"urgentLevel\":\"URGENT\",\"remark\":\"临时缺货，加急采购\",\"items\":[{\"productId\":5,\"quantity\":100,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-15 14:12:13', '0', '2026-06-15 14:12:13', '2026-06-15 14:12:13', 0);
INSERT INTO `sys_log` VALUES (879, 1, 'store_bj_cy', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-06-17 00:00:00\",\"urgentLevel\":\"EMERGENCY\",\"remark\":\"加急货，需求量大\",\"items\":[{\"productId\":6,\"quantity\":200,\"remark\":null},{\"productId\":7,\"quantity\":100,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-15 14:13:09', '0', '2026-06-15 14:13:09', '2026-06-15 14:13:09', 0);
INSERT INTO `sys_log` VALUES (880, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-15 14:14:50', '0', '2026-06-15 14:14:50', '2026-06-15 14:14:50', 0);
INSERT INTO `sys_log` VALUES (881, 2, 'store_bj_hd', '新增', '门店新建要货单 | 参数: {\"expectedArrivalTime\":\"2026-07-15 00:00:00\",\"urgentLevel\":\"NORMAL\",\"remark\":\"正常时间采购，不是很紧急\",\"items\":[{\"productId\":1,\"quantity\":200,\"remark\":null},{\"productId\":2,\"quantity\":50,\"remark\":null},{\"productId\":3,\"quantity\":100,\"remark\":null},{\"productId\":4,\"quantity\":300,\"remark\":null},{\"productId\":5,\"quantity\":200,\"remark\":null}]}', '门店要货', NULL, '127.0.0.1', 'store', '2026-06-15 14:16:12', '0', '2026-06-15 14:16:12', '2026-06-15 14:16:12', 0);
INSERT INTO `sys_log` VALUES (882, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 14:17:01', '0', '2026-06-15 14:17:01', '2026-06-15 14:17:01', 0);
INSERT INTO `sys_log` VALUES (883, 1, 'admin', '审核', '审核要货单 | 参数: {\"id\":71,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 14:17:39', '0', '2026-06-15 14:17:39', '2026-06-15 14:17:39', 0);
INSERT INTO `sys_log` VALUES (884, 1, 'admin', '审核', '审核要货单 | 参数: {\"id\":72,\"approved\":false,\"remark\":\"暂不采购该货品，该货品下架\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 14:18:31', '0', '2026-06-15 14:18:31', '2026-06-15 14:18:31', 0);
INSERT INTO `sys_log` VALUES (885, 1, 'admin', '审核', '审核要货单 | 参数: {\"id\":73,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 14:18:36', '0', '2026-06-15 14:18:36', '2026-06-15 14:18:36', 0);
INSERT INTO `sys_log` VALUES (886, 1, 'admin', '审核', '审核要货单 | 参数: {\"id\":74,\"approved\":true,\"remark\":\"\"}', '要货审核', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 14:18:39', '0', '2026-06-15 14:18:39', '2026-06-15 14:18:39', 0);
INSERT INTO `sys_log` VALUES (887, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-15 14:19:13', '0', '2026-06-15 14:19:13', '2026-06-15 14:19:13', 0);
INSERT INTO `sys_log` VALUES (888, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-15 14:32:46', '0', '2026-06-15 14:32:46', '2026-06-15 14:32:46', 0);
INSERT INTO `sys_log` VALUES (889, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 14:33:13', '0', '2026-06-15 14:33:13', '2026-06-15 14:33:13', 0);
INSERT INTO `sys_log` VALUES (890, 1, 'admin', '新增', '自动创建询价单 | 参数: {\"productIds\":[1,2],\"deadline\":\"2026-06-30 00:00:00\",\"validDays\":7,\"supplyRequirement\":\"保证产品质量\"}', '询价管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 14:33:59', '0', '2026-06-15 14:33:59', '2026-06-15 14:33:59', 0);
INSERT INTO `sys_log` VALUES (891, 1, 'admin', '新增', '自动创建询价单 | 参数: {\"productIds\":[3,4],\"deadline\":\"2026-06-30 00:00:00\",\"validDays\":7,\"supplyRequirement\":\"保证产品品质\"}', '询价管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 14:34:37', '0', '2026-06-15 14:34:37', '2026-06-15 14:34:37', 0);
INSERT INTO `sys_log` VALUES (892, 1, 'admin', '新增', '手动创建询价单 | 参数: {\"productIds\":[5,6,7],\"supplierIds\":[2,3],\"deadline\":\"2026-06-30 00:00:00\",\"validDays\":7,\"supplyRequirement\":\"保证产品品质\"}', '询价管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 14:35:03', '0', '2026-06-15 14:35:03', '2026-06-15 14:35:03', 0);
INSERT INTO `sys_log` VALUES (893, 1, 'supp_xinyuan', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_xinyuan\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-15 14:37:38', '0', '2026-06-15 14:37:38', '2026-06-15 14:37:38', 0);
INSERT INTO `sys_log` VALUES (894, 2, 'supp_hengtong', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_hengtong\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-15 14:40:33', '0', '2026-06-15 14:40:33', '2026-06-15 14:40:33', 0);
INSERT INTO `sys_log` VALUES (895, 3, 'supp_huanan', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_huanan\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-15 14:41:56', '0', '2026-06-15 14:41:56', '2026-06-15 14:41:56', 0);
INSERT INTO `sys_log` VALUES (896, 3, 'supp_huanan', '提交报价', '供应商提交报价，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":71,\"supplyCycle\":\"T+2\",\"deliveryMode\":\"LOGISTICS\",\"afterSaleDesc\":\"保证产品品质\",\"items\":[{\"inquiryItemId\":129,\"productId\":7,\"productName\":\"金龙鱼调和油\",\"productCode\":\"P0007\",\"specification\":\"5L*4桶\",\"unit\":\"BOX\",\"unitPrice\":250,\"quantity\":100,\"maxSupplyQuantity\":500,\"warranty\":\"DAYS_15\",\"remark\":null,\"productImage\":[],\"productVideo\":[]}]}', '供应商报价', NULL, '127.0.0.1', 'supplier', '2026-06-15 14:42:32', '0', '2026-06-15 14:42:32', '2026-06-15 14:42:32', 0);
INSERT INTO `sys_log` VALUES (897, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 14:56:59', '0', '2026-06-15 14:56:59', '2026-06-15 14:56:59', 0);
INSERT INTO `sys_log` VALUES (898, 1, 'admin', '下单', '择优下单，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":71}', '采购管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 14:57:46', '0', '2026-06-15 14:57:46', '2026-06-15 14:57:46', 0);
INSERT INTO `sys_log` VALUES (899, 5, 'supp_wangwang', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_wangwang\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-15 15:05:56', '0', '2026-06-15 15:05:56', '2026-06-15 15:05:56', 0);
INSERT INTO `sys_log` VALUES (900, 5, 'supp_wangwang', '提交报价', '供应商提交报价，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":70,\"supplyCycle\":\"T+2\",\"deliveryMode\":\"EXPRESS\",\"afterSaleDesc\":\"保证产品品质\",\"items\":[{\"inquiryItemId\":125,\"productId\":3,\"productName\":\"乐事薯片原味\",\"productCode\":\"P0003\",\"specification\":\"75g*12包\",\"unit\":\"BOX\",\"unitPrice\":300,\"quantity\":300,\"maxSupplyQuantity\":500,\"warranty\":\"NONE\",\"remark\":null,\"productImage\":[],\"productVideo\":[]}]}', '供应商报价', NULL, '127.0.0.1', 'supplier', '2026-06-15 15:06:28', '0', '2026-06-15 15:06:28', '2026-06-15 15:06:28', 0);
INSERT INTO `sys_log` VALUES (901, 1, 'admin', '下单', '择优下单，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":70}', '采购管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 15:19:15', '0', '2026-06-15 15:19:15', '2026-06-15 15:19:15', 0);
INSERT INTO `sys_log` VALUES (902, 1, 'admin', '下单', '择优下单，询价单ID: #{#vo.inquiryId} | 参数: {\"inquiryId\":69}', '采购管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 15:23:02', '0', '2026-06-15 15:23:02', '2026-06-15 15:23:02', 0);
INSERT INTO `sys_log` VALUES (903, 1, 'supp_xinyuan', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_xinyuan\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-15 15:25:55', '0', '2026-06-15 15:25:55', '2026-06-15 15:25:55', 0);
INSERT INTO `sys_log` VALUES (904, 1, 'supp_xinyuan', '配货', '供应商配货完成登记，订单ID: #{#id} | 参数: 40, {\"remark\":null}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-15 15:26:13', '0', '2026-06-15 15:26:13', '2026-06-15 15:26:13', 0);
INSERT INTO `sys_log` VALUES (905, 1, 'supp_xinyuan', '发货', '供应商发货登记，订单ID: #{#id} | 参数: 40, {\"shipDetails\":[{\"storeId\":1,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"},{\"storeId\":2,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"}]}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-15 15:26:29', '0', '2026-06-15 15:26:29', '2026-06-15 15:26:29', 0);
INSERT INTO `sys_log` VALUES (906, 1, 'supp_xinyuan', '配货', '供应商配货完成登记，订单ID: #{#id} | 参数: 38, {\"remark\":null}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-15 15:26:37', '0', '2026-06-15 15:26:37', '2026-06-15 15:26:37', 0);
INSERT INTO `sys_log` VALUES (907, 1, 'supp_xinyuan', '发货', '供应商发货登记，订单ID: #{#id} | 参数: 38, {\"shipDetails\":[{\"storeId\":1,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"},{\"storeId\":2,\"deliveryType\":\"LOGISTICS\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送达\"}]}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-15 15:27:04', '0', '2026-06-15 15:27:04', '2026-06-15 15:27:04', 0);
INSERT INTO `sys_log` VALUES (908, 2, 'supp_hengtong', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_hengtong\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-15 15:27:47', '0', '2026-06-15 15:27:47', '2026-06-15 15:27:47', 0);
INSERT INTO `sys_log` VALUES (909, 2, 'supp_hengtong', '配货', '供应商配货完成登记，订单ID: #{#id} | 参数: 36, {\"remark\":null}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-15 15:27:53', '0', '2026-06-15 15:27:53', '2026-06-15 15:27:53', 0);
INSERT INTO `sys_log` VALUES (910, 2, 'supp_hengtong', '发货', '供应商发货登记，订单ID: #{#id} | 参数: 36, {\"shipDetails\":[{\"storeId\":1,\"deliveryType\":\"DOOR_TO_DOOR\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送货上门\"},{\"storeId\":2,\"deliveryType\":\"DOOR_TO_DOOR\",\"logisticsCompany\":null,\"trackingNo\":null,\"remark\":\"准时送货上门\"}]}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-15 15:28:13', '0', '2026-06-15 15:28:13', '2026-06-15 15:28:13', 0);
INSERT INTO `sys_log` VALUES (911, 5, 'supp_wangwang', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_wangwang\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-15 15:28:30', '0', '2026-06-15 15:28:30', '2026-06-15 15:28:30', 0);
INSERT INTO `sys_log` VALUES (912, 5, 'supp_wangwang', '配货', '供应商配货完成登记，订单ID: #{#id} | 参数: 39, {\"remark\":null}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-15 15:28:40', '0', '2026-06-15 15:28:40', '2026-06-15 15:28:40', 0);
INSERT INTO `sys_log` VALUES (913, 5, 'supp_wangwang', '发货', '供应商发货登记，订单ID: #{#id} | 参数: 39, {\"shipDetails\":[{\"storeId\":1,\"deliveryType\":\"EXPRESS\",\"logisticsCompany\":\"顺丰速运\",\"trackingNo\":\"65892564852456\",\"remark\":null},{\"storeId\":2,\"deliveryType\":\"EXPRESS\",\"logisticsCompany\":\"顺丰速运\",\"trackingNo\":\"58645264879515\",\"remark\":null}]}', '供应商履约', NULL, '127.0.0.1', 'supplier', '2026-06-15 15:32:35', '0', '2026-06-15 15:32:35', '2026-06-15 15:32:35', 0);
INSERT INTO `sys_log` VALUES (914, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 15:33:34', '0', '2026-06-15 15:33:34', '2026-06-15 15:33:34', 0);
INSERT INTO `sys_log` VALUES (915, 1, 'admin', '异常标记', '管理员标记异常，订单ID: #{#orderId} | 参数: 40, {\"abnormalType\":\"QUALITY_ISSUE\",\"description\":\"商品存在质量问题\",\"evidenceImages\":null,\"evidenceFiles\":null}', '异常管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 15:38:36', '0', '2026-06-15 15:38:36', '2026-06-15 15:38:36', 0);
INSERT INTO `sys_log` VALUES (916, 1, 'supp_xinyuan', '登录', '供应商账号登录: #{#vo.username} | 参数: {\"username\":\"supp_xinyuan\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'supplier', '2026-06-15 15:39:08', '0', '2026-06-15 15:39:08', '2026-06-15 15:39:08', 0);
INSERT INTO `sys_log` VALUES (917, 1, 'supp_xinyuan', '响应', '供应商响应异常，异常ID: #{#abnormalId} | 参数: 14, {\"response\":\"补偿20000\"}', '供应商异常', NULL, '127.0.0.1', 'supplier', '2026-06-15 15:39:59', '0', '2026-06-15 15:39:59', '2026-06-15 15:39:59', 0);
INSERT INTO `sys_log` VALUES (918, 1, 'supp_xinyuan', '处理', '管理员处理异常，异常ID: #{#abnormalId} | 参数: 14, {\"handleMethod\":4,\"refundAmount\":null,\"compensationAmount\":20000,\"adminRemark\":\"供应商做出补偿性赔款\"}', '异常管理', NULL, '0:0:0:0:0:0:0:1', 'supplier', '2026-06-15 15:40:55', '0', '2026-06-15 15:40:55', '2026-06-15 15:40:55', 0);
INSERT INTO `sys_log` VALUES (919, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-15 15:41:44', '0', '2026-06-15 15:41:44', '2026-06-15 15:41:44', 0);
INSERT INTO `sys_log` VALUES (920, 2, 'store_bj_hd', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_hd\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-15 15:42:34', '0', '2026-06-15 15:42:34', '2026-06-15 15:42:34', 0);
INSERT INTO `sys_log` VALUES (921, 2, 'store_bj_hd', '新增', '门店提交异常工单，订单ID: #{#orderId} | 参数: 38, {\"abnormalType\":\"QUALITY_ISSUE\",\"description\":\"存在商品质量问题\",\"evidenceImages\":null,\"evidenceFiles\":null}', '门店异常', NULL, '127.0.0.1', 'store', '2026-06-15 15:44:01', '0', '2026-06-15 15:44:01', '2026-06-15 15:44:01', 0);
INSERT INTO `sys_log` VALUES (922, 2, 'store_bj_hd', '确认收货', '确认收货，订单ID: #{#id} | 参数: 39, {\"items\":[{\"orderItemId\":92,\"receivedQuantity\":0,\"qualityStatus\":\"QUALIFIED\"}],\"remark\":\"\"}', '门店收货', NULL, '127.0.0.1', 'store', '2026-06-15 15:44:20', '0', '2026-06-15 15:44:20', '2026-06-15 15:44:20', 0);
INSERT INTO `sys_log` VALUES (923, 2, 'store_bj_hd', '确认收货', '确认收货，订单ID: #{#id} | 参数: 36, {\"items\":[{\"orderItemId\":85,\"receivedQuantity\":200,\"qualityStatus\":\"QUALIFIED\"}],\"remark\":\"\"}', '门店收货', NULL, '127.0.0.1', 'store', '2026-06-15 15:44:24', '0', '2026-06-15 15:44:24', '2026-06-15 15:44:24', 0);
INSERT INTO `sys_log` VALUES (924, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-15 15:45:22', '0', '2026-06-15 15:45:22', '2026-06-15 15:45:22', 0);
INSERT INTO `sys_log` VALUES (925, 1, 'store_bj_cy', '确认收货', '确认收货，订单ID: #{#id} | 参数: 38, {\"items\":[{\"orderItemId\":88,\"receivedQuantity\":100,\"qualityStatus\":\"QUALIFIED\"}],\"remark\":\"\"}', '门店收货', NULL, '127.0.0.1', 'store', '2026-06-15 15:45:43', '0', '2026-06-15 15:45:43', '2026-06-15 15:45:43', 0);
INSERT INTO `sys_log` VALUES (926, 1, 'store_bj_cy', '确认收货', '确认收货，订单ID: #{#id} | 参数: 39, {\"items\":[{\"orderItemId\":91,\"receivedQuantity\":100,\"qualityStatus\":\"QUALIFIED\"}],\"remark\":\"\"}', '门店收货', NULL, '127.0.0.1', 'store', '2026-06-15 15:45:46', '0', '2026-06-15 15:45:46', '2026-06-15 15:45:46', 0);
INSERT INTO `sys_log` VALUES (927, 1, 'store_bj_cy', '确认收货', '确认收货，订单ID: #{#id} | 参数: 36, {\"items\":[{\"orderItemId\":86,\"receivedQuantity\":200,\"qualityStatus\":\"QUALIFIED\"}],\"remark\":\"\"}', '门店收货', NULL, '127.0.0.1', 'store', '2026-06-15 15:45:50', '0', '2026-06-15 15:45:50', '2026-06-15 15:45:50', 0);
INSERT INTO `sys_log` VALUES (928, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 17:51:06', '0', '2026-06-15 17:51:07', '2026-06-15 17:51:07', 0);
INSERT INTO `sys_log` VALUES (929, 1, 'admin', '修改密码', '修改密码 | 参数: {\"oldPassword\":\"***\",\"newPassword\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 17:51:30', '1', '2026-06-15 17:51:30', '2026-06-15 17:51:30', 0);
INSERT INTO `sys_log` VALUES (930, 1, 'admin', '修改密码', '修改密码 | 参数: {\"oldPassword\":\"***\",\"newPassword\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 17:51:53', '1', '2026-06-15 17:51:53', '2026-06-15 17:51:53', 0);
INSERT INTO `sys_log` VALUES (931, 1, 'admin', '新增', '新增用户: #{#vo.username} | 参数: {\"username\":\"test\",\"password\":\"***\",\"realName\":\"张三\",\"phone\":\"***\",\"email\":\"***\",\"roleId\":1,\"status\":\"0\"}', '用户管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 18:03:30', '0', '2026-06-15 18:03:30', '2026-06-15 18:03:30', 0);
INSERT INTO `sys_log` VALUES (932, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 18:04:03', '0', '2026-06-15 18:04:03', '2026-06-15 18:04:03', 0);
INSERT INTO `sys_log` VALUES (933, 1, 'admin', '修改密码', '修改密码 | 参数: {\"oldPassword\":\"***\",\"newPassword\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 18:04:20', '0', '2026-06-15 18:04:20', '2026-06-15 18:04:20', 0);
INSERT INTO `sys_log` VALUES (934, 1, 'admin', '登录', '用户登录: #{#vo.username} | 参数: {\"username\":\"admin\",\"password\":\"***\"}', '认证管理', NULL, '0:0:0:0:0:0:0:1', 'admin', '2026-06-15 18:04:23', '0', '2026-06-15 18:04:23', '2026-06-15 18:04:23', 0);
INSERT INTO `sys_log` VALUES (935, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-15 18:10:05', '0', '2026-06-15 18:10:05', '2026-06-15 18:10:05', 0);
INSERT INTO `sys_log` VALUES (936, 1, 'store_bj_cy', '密码修改', '门店账号修改密码 | 参数: {\"oldPassword\":\"***\",\"newPassword\":\"***\",\"confirmPassword\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-15 18:10:28', '1', '2026-06-15 18:10:28', '2026-06-15 18:10:28', 0);
INSERT INTO `sys_log` VALUES (937, 1, 'store_bj_cy', '密码修改', '门店账号修改密码 | 参数: {\"oldPassword\":\"***\",\"newPassword\":\"***\",\"confirmPassword\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-15 18:10:43', '0', '2026-06-15 18:10:43', '2026-06-15 18:10:43', 0);
INSERT INTO `sys_log` VALUES (938, 1, 'store_bj_cy', '登录', '门店账号登录: #{#vo.username} | 参数: {\"username\":\"store_bj_cy\",\"password\":\"***\"}', '认证管理', NULL, '127.0.0.1', 'store', '2026-06-15 18:11:08', '0', '2026-06-15 18:11:08', '2026-06-15 18:11:08', 0);

-- ----------------------------
-- Table structure for sys_menu
-- ----------------------------
DROP TABLE IF EXISTS `sys_menu`;
CREATE TABLE `sys_menu`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '菜单ID',
  `parent_id` bigint NULL DEFAULT 0 COMMENT '父菜单ID',
  `menu_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '菜单名称',
  `menu_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '菜单编码',
  `menu_type` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT 'menu' COMMENT '菜单类型: directory-目录 menu-菜单 button-按钮',
  `module` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '所属模块',
  `icon` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '菜单图标',
  `path` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '路由路径',
  `component` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '组件路径',
  `permission` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '权限标识',
  `sort_order` int NULL DEFAULT 0 COMMENT '排序号',
  `visible` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '是否可见: 0-显示 1-隐藏',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '状态: 0-启用 1-禁用',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '备注',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_menu_code`(`menu_code` ASC) USING BTREE,
  INDEX `idx_parent`(`parent_id` ASC) USING BTREE,
  INDEX `idx_status`(`status` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 7004 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '菜单表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of sys_menu
-- ----------------------------
INSERT INTO `sys_menu` VALUES (1, 7000, '要货审核', 'purchase_request', 'menu', NULL, 'DocumentChecked', '/purchase-request', 'purchase-request/index', 'purchaseRequest:view', 1, '0', '0', '要货审核', '2026-05-31 08:47:27', '2026-11-01 10:00:00', 0);
INSERT INTO `sys_menu` VALUES (2, 7000, '询价管理', 'inquiry', 'menu', NULL, 'Search', '/inquiry', 'inquiry/index', 'inquiry:view', 2, '0', '0', '询价管理', '2026-05-31 08:47:27', '2026-11-01 10:00:00', 0);
INSERT INTO `sys_menu` VALUES (3, 7000, '采购履约', 'purchase_order', 'menu', NULL, 'List', '/purchase-order', 'purchase-order/index', 'purchaseOrder:view', 3, '0', '0', '采购履约', '2026-05-31 08:47:27', '2026-11-01 10:00:00', 0);
INSERT INTO `sys_menu` VALUES (4, 7001, '商品管理', 'product', 'directory', NULL, 'Goods', '/product', '', 'product:view', 1, '0', '0', '商品管理', '2026-05-31 08:47:27', '2026-11-01 10:00:00', 0);
INSERT INTO `sys_menu` VALUES (6, 7001, '门店管理', 'store', 'menu', NULL, 'OfficeBuilding', '/store', 'store/index', 'store:view', 2, '0', '0', '门店管理', '2026-05-31 08:47:27', '2026-11-01 10:00:00', 0);
INSERT INTO `sys_menu` VALUES (7, 0, '门店详情', 'store_detail', 'menu', NULL, 'OfficeBuilding', '/store/detail/:id', 'store/detail', 'store:detail:view', 999, '1', '0', '门店详情（隐藏）', '2026-05-31 08:47:27', '2026-11-01 10:00:00', 0);
INSERT INTO `sys_menu` VALUES (8, 7001, '供应商管理', 'supplier', 'menu', NULL, 'UserFilled', '/supplier', 'supplier/index', 'supplier:view', 3, '0', '0', '供应商管理', '2026-05-31 08:47:27', '2026-11-01 10:00:00', 0);
INSERT INTO `sys_menu` VALUES (9, 0, '供应商档案', 'supplier_detail', 'menu', NULL, 'UserFilled', '/supplier/detail/:id', 'supplier/detail', 'supplier:detail:view', 999, '1', '0', '供应商档案（隐藏）', '2026-05-31 08:47:27', '2026-11-01 10:00:00', 0);
INSERT INTO `sys_menu` VALUES (10, 0, '数据报表', 'report', 'directory', NULL, 'DataLine', '/report', '', 'report:view', 3, '0', '0', '数据报表', '2026-05-31 08:47:27', '2026-11-01 10:00:00', 0);
INSERT INTO `sys_menu` VALUES (11, 0, '系统管理', 'system', 'directory', NULL, 'Setting', '/system', '', 'system:view', 4, '0', '0', '系统管理', '2026-05-31 08:47:27', '2026-11-01 10:00:00', 0);
INSERT INTO `sys_menu` VALUES (12, 4, '商品列表', 'product_list', 'menu', NULL, 'Goods', '/product', 'product/index', 'product:list:view', 1, '0', '0', '商品列表', '2026-05-31 08:47:27', '2026-05-31 08:47:27', 0);
INSERT INTO `sys_menu` VALUES (13, 4, '商品分类', 'product_category', 'menu', NULL, 'CollectionTag', '/product/category', 'product/category', 'product:category:view', 2, '0', '0', '商品分类', '2026-05-31 08:47:27', '2026-05-31 08:47:27', 0);
INSERT INTO `sys_menu` VALUES (14, 4, '供应商绑定', 'product_binding', 'menu', NULL, 'Link', '/product/binding', 'product/binding', 'product:binding:view', 3, '0', '0', '供应商绑定', '2026-05-31 08:47:27', '2026-05-31 08:47:27', 0);
INSERT INTO `sys_menu` VALUES (15, 11, '用户管理', 'system_user', 'menu', NULL, 'User', '/system/user', 'system/user-management', 'system:user:view', 1, '0', '0', '用户管理', '2026-05-31 08:47:27', '2026-05-31 08:47:27', 0);
INSERT INTO `sys_menu` VALUES (16, 11, '角色管理', 'system_role', 'menu', NULL, 'Avatar', '/system/role', 'system/role-management', 'system:role:view', 2, '0', '0', '角色管理', '2026-05-31 08:47:27', '2026-05-31 08:47:27', 0);
INSERT INTO `sys_menu` VALUES (18, 11, '菜单管理', 'system_menu', 'menu', NULL, 'Menu', '/system/menu', 'system/menu-management', 'system:menu:view', 4, '0', '0', '菜单管理', '2026-05-31 08:47:27', '2026-05-31 08:47:27', 0);
INSERT INTO `sys_menu` VALUES (19, 11, '数据字典', 'system_dictionary', 'menu', NULL, 'Document', '/system/dictionary', 'system/dictionary', 'system:dictionary:view', 5, '0', '0', '数据字典', '2026-05-31 08:47:27', '2026-05-31 08:47:27', 0);
INSERT INTO `sys_menu` VALUES (20, 11, '系统参数', 'system_config', 'menu', NULL, 'Tools', '/system/config', 'system/config', 'system:config:view', 6, '0', '0', '系统参数', '2026-05-31 08:47:27', '2026-05-31 08:47:27', 0);
INSERT INTO `sys_menu` VALUES (21, 11, '操作日志', 'system_logs', 'menu', NULL, 'DocumentCopy', '/system/logs', 'system/logs', 'system:logs:view', 7, '0', '0', '操作日志', '2026-05-31 08:47:27', '2026-05-31 08:47:27', 0);
INSERT INTO `sys_menu` VALUES (22, 11, '消息配置', 'system_message', 'menu', NULL, 'ChatDotRound', '/system/message', 'system/message', 'system:message:config:view', 8, '0', '0', '消息配置', '2026-05-31 08:47:27', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (23, 11, '消息管理', 'message', 'menu', NULL, 'Message', '/message', 'message/index', 'system:message:view', 9, '0', '0', '消息管理', '2026-05-31 08:47:27', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (24, 7000, '履约异常', 'purchase_order_abnormal', 'menu', NULL, 'WarningFilled', '/purchase-order/abnormal', 'purchase-order/abnormal', 'purchaseOrder:abnormal:view', 4, '0', '0', '履约异常管理', '2026-06-05 16:56:07', '2026-11-01 10:00:00', 0);
INSERT INTO `sys_menu` VALUES (176, 11, '文件管理', 'file', 'directory', NULL, 'Folder', '/file', '', 'file:view', 10, '0', '0', '文件管理', '2026-06-04 15:23:20', '2026-11-01 10:00:00', 0);
INSERT INTO `sys_menu` VALUES (177, 176, '文件配置', 'file-config', 'menu', NULL, 'Setting', '/file/config', 'file/file-config/index', 'file:config:view', 1, '0', '0', '文件配置', '2026-06-04 15:23:20', '2026-06-04 15:31:11', 0);
INSERT INTO `sys_menu` VALUES (178, 176, '文件列表', 'file-manage', 'menu', NULL, 'Files', '/file/manage', 'file/file-manage/index', 'file:list:view', 2, '0', '0', '文件列表', '2026-06-04 15:24:43', '2026-06-04 15:30:05', 0);
INSERT INTO `sys_menu` VALUES (1000, 10, '报表中心', 'report_overview', 'menu', NULL, 'DataLine', '/report', 'report/index', 'report:view', 1, '0', '0', '数据报表首页', '2026-11-01 10:00:00', '2026-11-01 10:00:00', 0);
INSERT INTO `sys_menu` VALUES (7000, 0, '采购管理', 'purchase', 'directory', NULL, 'ShoppingCart', '/purchase', '', 'purchase:view', 1, '0', '0', '采购管理（要货/询价/采购/异常）', '2026-11-01 10:00:00', '2026-11-01 10:00:00', 0);
INSERT INTO `sys_menu` VALUES (7001, 0, '基础档案', 'basic', 'directory', NULL, 'Files', '/basic', '', 'basic:view', 2, '0', '0', '基础档案（商品/门店/供应商）', '2026-11-01 10:00:00', '2026-11-01 10:00:00', 0);
INSERT INTO `sys_menu` VALUES (2001, 15, '新增用户', 'system_user_add', 'button', NULL, NULL, NULL, NULL, 'system:user:add', 1, '1', '0', '用户管理-新增用户', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2002, 15, '编辑用户', 'system_user_edit', 'button', NULL, NULL, NULL, NULL, 'system:user:edit', 2, '1', '0', '用户管理-编辑/启停用', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2003, 15, '删除用户', 'system_user_delete', 'button', NULL, NULL, NULL, NULL, 'system:user:delete', 3, '1', '0', '用户管理-删除用户', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2004, 15, '重置密码', 'system_user_reset_password', 'button', NULL, NULL, NULL, NULL, 'system:user:reset-password', 4, '1', '0', '用户管理-重置密码', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2005, 16, '新增角色', 'system_role_add', 'button', NULL, NULL, NULL, NULL, 'system:role:add', 1, '1', '0', '角色管理-新增角色', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2006, 16, '编辑角色', 'system_role_edit', 'button', NULL, NULL, NULL, NULL, 'system:role:edit', 2, '1', '0', '角色管理-编辑/启停用', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2007, 16, '删除角色', 'system_role_delete', 'button', NULL, NULL, NULL, NULL, 'system:role:delete', 3, '1', '0', '角色管理-删除角色', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2008, 16, '分配权限', 'system_role_assign', 'button', NULL, NULL, NULL, NULL, 'system:role:assign', 4, '1', '0', '角色管理-分配菜单权限', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2009, 18, '新增菜单', 'system_menu_add', 'button', NULL, NULL, NULL, NULL, 'system:menu:add', 1, '1', '0', '菜单管理-新增菜单', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2010, 18, '编辑菜单', 'system_menu_edit', 'button', NULL, NULL, NULL, NULL, 'system:menu:edit', 2, '1', '0', '菜单管理-编辑/启停用', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2011, 18, '删除菜单', 'system_menu_delete', 'button', NULL, NULL, NULL, NULL, 'system:menu:delete', 3, '1', '0', '菜单管理-删除菜单', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2012, 19, '维护字典', 'system_dictionary_edit', 'button', NULL, NULL, NULL, NULL, 'system:dictionary:edit', 1, '1', '0', '数据字典-新增/编辑/删除', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2013, 20, '维护参数', 'system_config_edit', 'button', NULL, NULL, NULL, NULL, 'system:config:edit', 1, '1', '0', '系统参数-新增/编辑/删除', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2014, 22, '维护消息配置', 'system_message_edit', 'button', NULL, NULL, NULL, NULL, 'system:message:edit', 1, '1', '0', '消息配置-新增/编辑/启停用', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2015, 23, '发送通知', 'system_message_send', 'button', NULL, NULL, NULL, NULL, 'system:message:send', 2, '1', '0', '消息管理-发送通知', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2016, 177, '维护文件配置', 'file_config_edit', 'button', NULL, NULL, NULL, NULL, 'file:config:edit', 1, '1', '0', '文件配置-新增/编辑/删除', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2017, 178, '删除文件', 'file_delete', 'button', NULL, NULL, NULL, NULL, 'file:delete', 1, '1', '0', '文件列表-删除文件', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2018, 1, '要货审核', 'purchase_request_audit', 'button', NULL, NULL, NULL, NULL, 'purchaseRequest:audit', 1, '1', '0', '要货审核-审核/批量审核', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2019, 1, '导入汇总', 'purchase_request_import', 'button', NULL, NULL, NULL, NULL, 'purchaseRequest:import', 2, '1', '0', '要货审核-导入汇总', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2020, 2, '创建询价', 'inquiry_create', 'button', NULL, NULL, NULL, NULL, 'inquiry:create', 1, '1', '0', '询价管理-自动/手动/直接询价', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2021, 2, '定标与报价操作', 'inquiry_award', 'button', NULL, NULL, NULL, NULL, 'inquiry:award', 2, '1', '0', '询价管理-选中/取消/调价/分配/关闭', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2022, 3, '生成采购单', 'purchase_order_create', 'button', NULL, NULL, NULL, NULL, 'purchaseOrder:create', 1, '1', '0', '采购履约-生成采购单', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2023, 3, '编辑采购单', 'purchase_order_edit', 'button', NULL, NULL, NULL, NULL, 'purchaseOrder:edit', 2, '1', '0', '采购履约-编辑采购单', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2024, 24, '处理异常', 'purchase_order_abnormal_handle', 'button', NULL, NULL, NULL, NULL, 'purchaseOrder:abnormal:handle', 1, '1', '0', '履约异常-标记/处理/关闭', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2025, 12, '维护商品', 'product_edit', 'button', NULL, NULL, NULL, NULL, 'product:edit', 1, '1', '0', '商品列表-新增/编辑/上下架/删除', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2026, 13, '维护分类', 'product_category_edit', 'button', NULL, NULL, NULL, NULL, 'product:category:edit', 1, '1', '0', '商品分类-新增/编辑/删除', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2027, 14, '维护供应商绑定', 'product_binding_edit', 'button', NULL, NULL, NULL, NULL, 'product:binding:edit', 1, '1', '0', '供应商绑定-绑定/解绑', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2028, 6, '维护门店', 'store_edit', 'button', NULL, NULL, NULL, NULL, 'store:edit', 1, '1', '0', '门店管理-新增/编辑/启停用/删除', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2029, 6, '维护门店账号', 'store_account_edit', 'button', NULL, NULL, NULL, NULL, 'store:account:edit', 2, '1', '0', '门店账号-新增/编辑/启停用/重置密码', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2030, 8, '维护供应商', 'supplier_edit', 'button', NULL, NULL, NULL, NULL, 'supplier:edit', 1, '1', '0', '供应商管理-新增/编辑/启停用/删除', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2031, 8, '供应商审核', 'supplier_audit', 'button', NULL, NULL, NULL, NULL, 'supplier:audit', 2, '1', '0', '供应商管理-准入审核', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2032, 8, '维护供应商账号', 'supplier_account_edit', 'button', NULL, NULL, NULL, NULL, 'supplier:account:edit', 3, '1', '0', '供应商账号-新增/编辑/启停用/重置密码', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
INSERT INTO `sys_menu` VALUES (2033, 1000, '导出报表', 'report_export', 'button', NULL, NULL, NULL, NULL, 'report:export', 1, '1', '0', '报表中心-导出', '2026-11-05 00:00:00', '2026-11-05 00:00:00', 0);
-- ----------------------------
-- Table structure for sys_notice_config
-- ----------------------------
DROP TABLE IF EXISTS `sys_notice_config`;
CREATE TABLE `sys_notice_config`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '配置ID',
  `notice_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '通知名称',
  `notice_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '通知编码',
  `notice_type` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT 'business' COMMENT '通知类型: business-业务通知 warning-预警提醒 system-系统消息',
  `sms_enabled` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '1' COMMENT '短信通知: 0-关闭 1-开启',
  `sys_enabled` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '1' COMMENT '系统站内信: 0-关闭 1-开启',
  `email_enabled` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '邮件推送: 0-关闭 1-开启',
  `trigger_rule` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '触发规则说明',
  `remark` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '备注',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '状态: 0-启用 1-禁用',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_notice_code`(`notice_code` ASC) USING BTREE,
  INDEX `idx_notice_type`(`notice_type` ASC) USING BTREE,
  INDEX `idx_status`(`status` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 7 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '消息通知配置表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of sys_notice_config
-- ----------------------------
INSERT INTO `sys_notice_config` VALUES (2, '要货审核通知', 'PURCHASE_REQUEST', 'business', '1', '0', '1', '门店提交要货申请时通知管理员；管理员审核通过或驳回时通知门店', '包含：新要货申请、审核通过、审核驳回', '0', '2026-06-04 12:27:54', '2026-06-07 15:41:21', 0);
INSERT INTO `sys_notice_config` VALUES (3, '询价报价通知', 'INQUIRY', 'business', '1', '0', '1', '询价单创建时通知供应商；供应商提交报价时通知管理员；评标完成时通知供应商中标/未中标', '包含：询价邀请、报价提交、中标通知、未中标通知', '0', '2026-06-04 12:27:54', '2026-06-07 15:41:22', 0);
INSERT INTO `sys_notice_config` VALUES (4, '采购履约通知', 'PURCHASE_ORDER', 'business', '1', '0', '1', '采购单创建时通知供应商；供应商发货时通知门店；门店确认收货时通知供应商；履约异常时通知供应商和管理员', '包含：新采购单、发货通知、收货确认、履约异常', '0', '2026-06-04 12:27:54', '2026-06-07 15:41:23', 0);
INSERT INTO `sys_notice_config` VALUES (5, '系统通知', 'SYSTEM', 'system', '1', '0', '1', '系统级通知，如系统维护公告、版本更新提醒等', '系统广播消息', '0', '2026-06-04 12:27:54', '2026-06-07 15:41:24', 0);

-- ----------------------------
-- Table structure for sys_notification
-- ----------------------------
DROP TABLE IF EXISTS `sys_notification`;
CREATE TABLE `sys_notification`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '通知ID',
  `receiver_id` bigint NOT NULL COMMENT '接收人ID',
  `receiver_type` tinyint NULL DEFAULT 0 COMMENT '接收人类型: 0-门店 1-供应商 2-平台管理员',
  `title` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '通知标题',
  `content` text CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL COMMENT '通知内容',
  `notify_type` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '通知类型',
  `notify_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '通知编码',
  `is_read` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '是否已读: 0-未读 1-已读',
  `read_time` datetime NULL DEFAULT NULL COMMENT '阅读时间',
  `push_channel` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '推送渠道: 0-站内 1-小程序模板 2-全部',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_receiver`(`receiver_id` ASC, `receiver_type` ASC) USING BTREE,
  INDEX `idx_unread`(`is_read` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 271 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '消息通知表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of sys_notification
-- ----------------------------
INSERT INTO `sys_notification` VALUES (168, 0, 2, '新要货申请', '北京朝阳门店 提交了要货申请【PR2064654162082988032】，共5项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-10 18:21:26', '2026-06-10 18:21:26', 0);
INSERT INTO `sys_notification` VALUES (169, 0, 2, '新要货申请', '北京朝阳门店 提交了要货申请【PR2064654318819934208】，共1项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-10 18:22:03', '2026-06-10 18:22:03', 0);
INSERT INTO `sys_notification` VALUES (170, 0, 2, '新要货申请', '北京朝阳门店 提交了要货申请【PR2064654486252355584】，共3项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-10 18:22:43', '2026-06-10 18:22:43', 0);
INSERT INTO `sys_notification` VALUES (171, 0, 2, '新要货申请', '北京朝阳门店 提交了要货申请【PR2064654696433123328】，共5项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-10 18:23:33', '2026-06-10 18:23:33', 0);
INSERT INTO `sys_notification` VALUES (172, 0, 2, '新要货申请', '北京朝阳门店 提交了要货申请【PR2064654909101113344】，共2项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-10 18:24:24', '2026-06-10 18:24:24', 0);
INSERT INTO `sys_notification` VALUES (173, 0, 2, '新要货申请', '北京海淀门店 提交了要货申请【PR2064667043193225216】，共4项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-10 19:12:37', '2026-06-10 19:12:37', 0);
INSERT INTO `sys_notification` VALUES (174, 0, 2, '新要货申请', '北京海淀门店 提交了要货申请【PR2064667156317798400】，共1项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-10 19:13:04', '2026-06-10 19:13:04', 0);
INSERT INTO `sys_notification` VALUES (175, 0, 2, '供应商已报价', '北京鑫源食品有限公司 已完成询价【INQC1175990AB7D4854】的报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-10 19:18:35', '2026-06-10 19:18:35', 0);
INSERT INTO `sys_notification` VALUES (176, 0, 2, '供应商已报价', '北京鑫源食品有限公司 已完成询价【INQ896BE82CF0D64016】的报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-10 19:22:43', '2026-06-10 19:22:43', 0);
INSERT INTO `sys_notification` VALUES (177, 0, 2, '供应商已报价', '上海恒通日用品有限公司 已完成询价【INQ896BE82CF0D64016】的报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-10 19:24:17', '2026-06-10 19:24:17', 0);
INSERT INTO `sys_notification` VALUES (178, 0, 2, '供应商已报价', '广州华南粮油有限公司 已完成询价【INQ82D0BE46517240DD】的报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-10 19:25:01', '2026-06-10 19:25:01', 0);
INSERT INTO `sys_notification` VALUES (179, 0, 2, '供应商已报价', '广州华南粮油有限公司 已完成询价【INQ896BE82CF0D64016】的报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-10 19:25:29', '2026-06-10 19:25:29', 0);
INSERT INTO `sys_notification` VALUES (180, 0, 2, '供应商已报价', '深圳佳美生鲜有限公司 已完成询价【INQE572289E424948FF】的报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-10 19:26:44', '2026-06-10 19:26:44', 0);
INSERT INTO `sys_notification` VALUES (181, 0, 2, '供应商已报价', '深圳佳美生鲜有限公司 已完成询价【INQ5745917C65D84A3C】的报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-10 19:27:18', '2026-06-10 19:27:18', 0);
INSERT INTO `sys_notification` VALUES (182, 0, 2, '履约异常', '采购单【PO87F5066F709A4025】出现履约异常，请及时处理', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-10 19:34:45', '2026-06-10 19:34:45', 0);
INSERT INTO `sys_notification` VALUES (183, 0, 2, '新要货申请', '北京朝阳门店 提交了要货申请【PR2064871245110607872】，共4项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-11 08:44:02', '2026-06-11 08:44:02', 0);
INSERT INTO `sys_notification` VALUES (184, 0, 2, '新要货申请', '北京海淀门店 提交了要货申请【PR2064871562443259904】，共4项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-11 08:45:18', '2026-06-11 08:45:18', 0);
INSERT INTO `sys_notification` VALUES (185, 0, 2, '新要货申请', '上海浦东门店 提交了要货申请【PR2064871844728307712】，共4项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-11 08:46:25', '2026-06-11 08:46:25', 0);
INSERT INTO `sys_notification` VALUES (186, 0, 2, '新要货申请', '广州天河门店 提交了要货申请【PR2064872084244037632】，共4项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-11 08:47:23', '2026-06-11 08:47:23', 0);
INSERT INTO `sys_notification` VALUES (187, 0, 2, '新要货申请', '深圳南山门店 提交了要货申请【PR2064872301508984832】，共2项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-11 08:48:14', '2026-06-11 08:48:14', 0);
INSERT INTO `sys_notification` VALUES (188, 0, 2, '供应商已报价', '北京鑫源食品有限公司 已完成询价【INQE2D91310921E489F】的报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-11 08:52:28', '2026-06-11 08:52:28', 0);
INSERT INTO `sys_notification` VALUES (189, 0, 2, '履约异常', '采购单【PO71FAB71FCFB44708】出现履约异常，请及时处理', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-11 08:55:31', '2026-06-11 08:55:31', 0);
INSERT INTO `sys_notification` VALUES (190, 0, 2, '新要货申请', '北京朝阳门店 提交了要货申请【PR2064877990243557376】，共2项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-11 09:10:51', '2026-06-11 09:10:51', 0);
INSERT INTO `sys_notification` VALUES (191, 0, 2, '新要货申请', '北京海淀门店 提交了要货申请【PR2064878192987824128】，共2项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-11 09:11:39', '2026-06-11 09:11:39', 0);
INSERT INTO `sys_notification` VALUES (192, 0, 2, '供应商已报价', '北京鑫源食品有限公司 已完成询价【INQ095EA3D8870645F7】的报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-11 09:13:51', '2026-06-11 09:13:51', 0);
INSERT INTO `sys_notification` VALUES (193, 0, 2, '履约异常', '采购单【PODAB03F9D27894188】出现履约异常，请及时处理', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-11 09:16:37', '2026-06-11 09:16:37', 0);
INSERT INTO `sys_notification` VALUES (194, 0, 2, '新要货申请', '北京朝阳门店 提交了要货申请【PR2064901837856518144】，共2项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-11 10:45:36', '2026-06-11 10:45:36', 0);
INSERT INTO `sys_notification` VALUES (195, 0, 2, '新要货申请', '北京海淀门店 提交了要货申请【PR2064902061459058688】，共2项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-11 10:46:30', '2026-06-11 10:46:30', 0);
INSERT INTO `sys_notification` VALUES (196, 0, 2, '供应商已报价', '北京鑫源食品有限公司 已完成询价【INQ0078E94C8FF04624】的报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-11 10:48:45', '2026-06-11 10:48:45', 0);
INSERT INTO `sys_notification` VALUES (197, 0, 2, '履约异常', '采购单【POB185B2526DC44AC4】出现履约异常，请及时处理', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-11 10:50:32', '2026-06-11 10:50:32', 0);
INSERT INTO `sys_notification` VALUES (198, 0, 2, '新要货申请', '北京朝阳门店 提交了要货申请【PR2064906224096063488】，共1项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-11 11:03:02', '2026-06-11 11:03:02', 0);
INSERT INTO `sys_notification` VALUES (199, 0, 2, '新要货申请', '北京海淀门店 提交了要货申请【PR2064906451540586496】，共1项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-11 11:03:56', '2026-06-11 11:03:56', 0);
INSERT INTO `sys_notification` VALUES (200, 0, 2, '供应商已报价', '北京鑫源食品有限公司 已完成询价【INQ085D6921E91E46E9】的报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-11 11:06:07', '2026-06-11 11:06:07', 0);
INSERT INTO `sys_notification` VALUES (201, 0, 2, '履约异常', '采购单【POBD984F663F724A64】出现履约异常，请及时处理', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-11 11:12:30', '2026-06-11 11:12:30', 0);
INSERT INTO `sys_notification` VALUES (202, 0, 2, '新要货申请', '北京海淀门店 提交了要货申请【PR2064929825830588416】，共1项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-11 12:36:49', '2026-06-11 12:36:49', 0);
INSERT INTO `sys_notification` VALUES (203, 0, 2, '新要货申请', '北京朝阳门店 提交了要货申请【PR2064930014599434240】，共1项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-11 12:37:34', '2026-06-11 12:37:34', 0);
INSERT INTO `sys_notification` VALUES (204, 0, 2, '供应商已报价', '北京鑫源食品有限公司 已完成询价【INQF0971CBC61AB46F1】的报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-11 12:39:12', '2026-06-11 12:39:12', 0);
INSERT INTO `sys_notification` VALUES (205, 0, 2, '履约异常', '采购单【PO0EF677363C5B438B】出现履约异常，请及时处理', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-11 12:41:02', '2026-06-11 12:41:02', 0);
INSERT INTO `sys_notification` VALUES (206, 0, 2, '新要货申请', '北京朝阳门店 提交了要货申请【PR2064986786966134784】，共1项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-11 16:23:10', '2026-06-11 16:23:10', 0);
INSERT INTO `sys_notification` VALUES (207, 0, 2, '新要货申请', '北京海淀门店 提交了要货申请【PR2064987481706455040】，共1项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-11 16:25:55', '2026-06-11 16:25:55', 0);
INSERT INTO `sys_notification` VALUES (208, 0, 2, '供应商已报价', '北京鑫源食品有限公司 已完成询价【INQA500E10DD7D647AE】的报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-11 16:33:05', '2026-06-11 16:33:05', 0);
INSERT INTO `sys_notification` VALUES (209, 0, 2, '履约异常', '采购单【PO4F83E0861F8C405C】出现履约异常，请及时处理', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-11 16:34:48', '2026-06-11 16:34:48', 0);
INSERT INTO `sys_notification` VALUES (210, 0, 2, '新要货申请', '北京朝阳门店 提交了要货申请【PR2065008848631881728】，共1项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-11 17:50:50', '2026-06-11 17:50:50', 0);
INSERT INTO `sys_notification` VALUES (211, 0, 2, '新要货申请', '北京海淀门店 提交了要货申请【PR2065009313419485184】，共1项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-11 17:52:40', '2026-06-11 17:52:40', 0);
INSERT INTO `sys_notification` VALUES (212, 0, 2, '供应商已报价', '北京鑫源食品有限公司 已完成询价【INQ29563C058CA24096】的报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-11 17:55:16', '2026-06-11 17:55:16', 0);
INSERT INTO `sys_notification` VALUES (213, 0, 2, '履约异常', '采购单【POC125224FD4514DF3】出现履约异常，请及时处理', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-11 17:59:39', '2026-06-11 17:59:39', 0);
INSERT INTO `sys_notification` VALUES (214, 0, 2, '新要货申请', '北京朝阳门店 提交了要货申请【PR2065240960693792768】，共1项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-12 09:13:10', '2026-06-12 09:13:10', 0);
INSERT INTO `sys_notification` VALUES (215, 0, 2, '新要货申请', '北京海淀门店 提交了要货申请【PR2065241194631098368】，共1项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-12 09:14:05', '2026-06-12 09:14:05', 0);
INSERT INTO `sys_notification` VALUES (216, 0, 2, '供应商已报价', '北京鑫源食品有限公司 已完成询价【INQDCFE37D9C9864263】的报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-12 09:16:18', '2026-06-12 09:16:18', 0);
INSERT INTO `sys_notification` VALUES (217, 0, 2, '履约异常', '采购单【POA11CC2A2A2E8428A】出现履约异常，请及时处理', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-12 09:17:59', '2026-06-12 09:17:59', 0);
INSERT INTO `sys_notification` VALUES (218, 0, 2, '新要货申请', '北京朝阳门店 提交了要货申请【PR2065261848046702592】，共3项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-12 10:36:09', '2026-06-12 10:36:09', 0);
INSERT INTO `sys_notification` VALUES (219, 0, 2, '新要货申请', '北京海淀门店 提交了要货申请【PR2065262083527512064】，共3项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-12 10:37:06', '2026-06-12 10:37:06', 0);
INSERT INTO `sys_notification` VALUES (220, 1, 0, '要货申请通过', '您的要货申请【PR2065261848046702592】已审核通过，将进入采购流程', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-12 12:16:46', '2026-06-12 12:16:46', 0);
INSERT INTO `sys_notification` VALUES (221, 1, 1, '新询价邀请', '您有一笔新的询价【INQCEDDABDEDA804D24】，请及时报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-12 12:17:37', '2026-06-12 12:17:37', 0);
INSERT INTO `sys_notification` VALUES (222, 0, 2, '供应商已报价', '北京鑫源食品有限公司 已完成询价【INQCEDDABDEDA804D24】的报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-12 12:19:04', '2026-06-12 12:19:04', 0);
INSERT INTO `sys_notification` VALUES (223, 0, 2, '供应商已报价', '杭州旺旺零食有限公司 已完成询价【INQCEDDABDEDA804D24】的报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-12 12:23:51', '2026-06-12 12:23:51', 0);
INSERT INTO `sys_notification` VALUES (224, 0, 2, '新要货申请', '北京朝阳门店 提交了要货申请【PR2065289420952412160】，共2项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-12 12:25:43', '2026-06-12 12:25:43', 0);
INSERT INTO `sys_notification` VALUES (225, 0, 2, '新要货申请', '北京海淀门店 提交了要货申请【PR2065289653606260736】，共2项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-12 12:26:39', '2026-06-12 12:26:39', 0);
INSERT INTO `sys_notification` VALUES (226, 1, 0, '要货申请通过', '您的要货申请【PR2065289420952412160】已审核通过，将进入采购流程', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-12 12:27:04', '2026-06-12 12:27:04', 0);
INSERT INTO `sys_notification` VALUES (227, 1, 1, '新询价邀请', '您有一笔新的询价【INQ19146779C18C4BF4】，请及时报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-12 12:27:44', '2026-06-12 12:27:44', 0);
INSERT INTO `sys_notification` VALUES (228, 0, 2, '供应商已报价', '北京鑫源食品有限公司 已完成询价【INQ19146779C18C4BF4】的报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-12 12:28:50', '2026-06-12 12:28:50', 0);
INSERT INTO `sys_notification` VALUES (229, 1, 1, '中标通知', '恭喜！您在询价【INQ19146779C18C4BF4】中中标，请查看采购单', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-12 12:30:19', '2026-06-12 12:30:19', 0);
INSERT INTO `sys_notification` VALUES (230, 1, 1, '新采购单', '您有一笔新的采购单【PODAB98DA8BC5C4AD7】，请及时配货', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-12 12:30:19', '2026-06-12 12:30:19', 0);
INSERT INTO `sys_notification` VALUES (231, 1, 1, '中标通知', '恭喜！您在询价【INQCEDDABDEDA804D24】中中标，请查看采购单', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-12 12:36:06', '2026-06-12 12:36:06', 0);
INSERT INTO `sys_notification` VALUES (232, 1, 1, '新采购单', '您有一笔新的采购单【PO3EA9F11926EA4304】，请及时配货', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-12 12:36:06', '2026-06-12 12:36:06', 0);
INSERT INTO `sys_notification` VALUES (233, 1, 0, '发货通知', '供应商北京鑫源食品有限公司已发货，采购单【PODAB98DA8BC5C4AD7】，请注意收货', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-12 12:41:16', '2026-06-12 12:41:16', 0);
INSERT INTO `sys_notification` VALUES (234, 1, 0, '发货通知', '供应商北京鑫源食品有限公司已发货，采购单【PO3EA9F11926EA4304】，请注意收货', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-12 12:41:34', '2026-06-12 12:41:34', 0);
INSERT INTO `sys_notification` VALUES (235, 1, 0, '发货通知', '供应商杭州旺旺零食有限公司已发货，采购单【PO948F326E4D0D4B29】，请注意收货', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-12 12:42:47', '2026-06-12 12:42:47', 0);
INSERT INTO `sys_notification` VALUES (236, 1, 1, '收货确认', '门店北京朝阳门店已确认收货，采购单【PO3EA9F11926EA4304】', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-12 12:43:30', '2026-06-12 12:43:30', 0);
INSERT INTO `sys_notification` VALUES (237, 1, 1, '收货确认', '门店北京朝阳门店已确认收货，采购单【PODAB98DA8BC5C4AD7】', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-12 12:44:44', '2026-06-12 12:44:44', 0);
INSERT INTO `sys_notification` VALUES (238, 1, 1, '收货确认', '门店北京海淀门店已确认收货，采购单【PO3EA9F11926EA4304】', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-12 12:45:17', '2026-06-12 12:45:17', 0);
INSERT INTO `sys_notification` VALUES (239, 1, 1, '收货确认', '门店北京海淀门店已确认收货，采购单【PODAB98DA8BC5C4AD7】', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-12 12:45:25', '2026-06-12 12:45:25', 0);
INSERT INTO `sys_notification` VALUES (240, 1, 1, '收货确认', '门店北京海淀门店已确认收货，采购单【POA11CC2A2A2E8428A】', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-12 12:45:38', '2026-06-12 12:45:38', 0);
INSERT INTO `sys_notification` VALUES (241, 0, 2, '新要货申请', '北京朝阳门店 提交了要货申请【PR2066403177975848960】，共3项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-15 14:11:24', '2026-06-15 14:11:24', 0);
INSERT INTO `sys_notification` VALUES (242, 0, 2, '新要货申请', '北京朝阳门店 提交了要货申请【PR2066403382196510720】，共1项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-15 14:12:12', '2026-06-15 14:12:12', 0);
INSERT INTO `sys_notification` VALUES (243, 0, 2, '新要货申请', '北京朝阳门店 提交了要货申请【PR2066403619455705088】，共2项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-15 14:13:09', '2026-06-15 14:13:09', 0);
INSERT INTO `sys_notification` VALUES (244, 0, 2, '新要货申请', '北京海淀门店 提交了要货申请【PR2066404383947300864】，共5项商品，请及时审核', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-15 14:16:11', '2026-06-15 14:16:11', 0);
INSERT INTO `sys_notification` VALUES (245, 1, 0, '要货申请通过', '您的要货申请【PR2066403177975848960】已审核通过，将进入采购流程', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-15 14:17:38', '2026-06-15 14:17:38', 0);
INSERT INTO `sys_notification` VALUES (246, 1, 0, '要货申请驳回', '您的要货申请【PR2066403382196510720】已被驳回，原因：暂不采购该货品，该货品下架', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-15 14:18:31', '2026-06-15 14:18:31', 0);
INSERT INTO `sys_notification` VALUES (247, 1, 0, '要货申请通过', '您的要货申请【PR2066403619455705088】已审核通过，将进入采购流程', 'business', 'PURCHASE_REQUEST', '0', NULL, '0', '2026-06-15 14:18:36', '2026-06-15 14:18:36', 0);
INSERT INTO `sys_notification` VALUES (248, 1, 1, '新询价邀请', '您有一笔新的询价【INQ8FAEC7BC4B234D1B】，请及时报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-15 14:33:59', '2026-06-15 14:33:59', 0);
INSERT INTO `sys_notification` VALUES (249, 1, 1, '新询价邀请', '您有一笔新的询价【INQ96623601A69F4428】，请及时报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-15 14:34:36', '2026-06-15 14:34:36', 0);
INSERT INTO `sys_notification` VALUES (250, 0, 2, '供应商已报价', '北京鑫源食品有限公司 已完成询价【INQ8FAEC7BC4B234D1B】的报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-15 14:38:56', '2026-06-15 14:38:56', 0);
INSERT INTO `sys_notification` VALUES (251, 0, 2, '供应商已报价', '北京鑫源食品有限公司 已完成询价【INQ96623601A69F4428】的报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-15 14:39:40', '2026-06-15 14:39:40', 0);
INSERT INTO `sys_notification` VALUES (252, 0, 2, '供应商已报价', '上海恒通日用品有限公司 已完成询价【INQC67CE1169D354803】的报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-15 14:41:17', '2026-06-15 14:41:17', 0);
INSERT INTO `sys_notification` VALUES (253, 0, 2, '供应商已报价', '广州华南粮油有限公司 已完成询价【INQC67CE1169D354803】的报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-15 14:42:31', '2026-06-15 14:42:31', 0);
INSERT INTO `sys_notification` VALUES (254, 0, 2, '供应商已报价', '杭州旺旺零食有限公司 已完成询价【INQ96623601A69F4428】的报价', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-15 15:06:28', '2026-06-15 15:06:28', 0);
INSERT INTO `sys_notification` VALUES (255, 1, 1, '中标通知', '恭喜！您在询价【INQ96623601A69F4428】中中标，请查看采购单', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-15 15:19:15', '2026-06-15 15:19:15', 0);
INSERT INTO `sys_notification` VALUES (256, 1, 1, '新采购单', '您有一笔新的采购单【PODC7294CE427B46FE】，请及时配货', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-15 15:19:15', '2026-06-15 15:19:15', 0);
INSERT INTO `sys_notification` VALUES (257, 1, 1, '中标通知', '恭喜！您在询价【INQ8FAEC7BC4B234D1B】中中标，请查看采购单', 'business', 'INQUIRY', '0', NULL, '0', '2026-06-15 15:23:01', '2026-06-15 15:23:01', 0);
INSERT INTO `sys_notification` VALUES (258, 1, 1, '新采购单', '您有一笔新的采购单【PO380F42F2B4594F30】，请及时配货', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-15 15:23:01', '2026-06-15 15:23:01', 0);
INSERT INTO `sys_notification` VALUES (259, 1, 0, '发货通知', '供应商北京鑫源食品有限公司已发货，采购单【PO380F42F2B4594F30】，请注意收货', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-15 15:26:29', '2026-06-15 15:26:29', 0);
INSERT INTO `sys_notification` VALUES (260, 1, 0, '发货通知', '供应商北京鑫源食品有限公司已发货，采购单【PODC7294CE427B46FE】，请注意收货', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-15 15:27:03', '2026-06-15 15:27:03', 0);
INSERT INTO `sys_notification` VALUES (261, 1, 0, '发货通知', '供应商上海恒通日用品有限公司已发货，采购单【PO2683A46AC8374BA8】，请注意收货', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-15 15:28:12', '2026-06-15 15:28:12', 0);
INSERT INTO `sys_notification` VALUES (262, 1, 0, '发货通知', '供应商杭州旺旺零食有限公司已发货，采购单【POB2B50F81B3904054】，请注意收货', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-15 15:32:34', '2026-06-15 15:32:34', 0);
INSERT INTO `sys_notification` VALUES (263, 1, 0, '订单异常通知', '采购单【PO380F42F2B4594F30】被管理员标记为异常，请关注', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-15 15:38:36', '2026-06-15 15:38:36', 0);
INSERT INTO `sys_notification` VALUES (264, 1, 1, '履约异常', '采购单【PO380F42F2B4594F30】被管理员标记为异常，请及时处理', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-15 15:38:36', '2026-06-15 15:38:36', 0);
INSERT INTO `sys_notification` VALUES (265, 0, 2, '履约异常', '采购单【PO380F42F2B4594F30】被管理员标记为异常', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-15 15:38:36', '2026-06-15 15:38:36', 0);
INSERT INTO `sys_notification` VALUES (266, 1, 1, '履约异常', '采购单【PO380F42F2B4594F30】被管理员标记为异常，请及时处理', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-15 15:38:36', '2026-06-15 15:38:36', 0);
INSERT INTO `sys_notification` VALUES (267, 0, 2, '履约异常', '采购单【PO380F42F2B4594F30】被管理员标记为异常', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-15 15:38:36', '2026-06-15 15:38:36', 0);
INSERT INTO `sys_notification` VALUES (268, 1, 1, '履约异常', '采购单【PODC7294CE427B46FE】出现履约异常，请及时处理', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-15 15:44:00', '2026-06-15 15:44:00', 0);
INSERT INTO `sys_notification` VALUES (269, 0, 2, '履约异常', '采购单【PODC7294CE427B46FE】出现履约异常，请及时处理', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-15 15:44:00', '2026-06-15 15:44:00', 0);
INSERT INTO `sys_notification` VALUES (270, 1, 1, '收货确认', '门店北京朝阳门店已确认收货，采购单【PODC7294CE427B46FE】', 'business', 'PURCHASE_ORDER', '0', NULL, '0', '2026-06-15 15:45:43', '2026-06-15 15:45:43', 0);

-- ----------------------------
-- Table structure for sys_role
-- ----------------------------
DROP TABLE IF EXISTS `sys_role`;
CREATE TABLE `sys_role`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '角色ID',
  `role_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '角色名称',
  `role_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '角色编码',
  `description` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '角色描述',
  `sort_order` int NULL DEFAULT 0 COMMENT '排序号',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '状态: 0-启用 1-禁用',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_role_code`(`role_code` ASC) USING BTREE,
  INDEX `idx_status`(`status` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 6 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '角色表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of sys_role
-- ----------------------------
INSERT INTO `sys_role` VALUES (1, '超级管理员', 'SUPER_ADMIN', '系统最高权限角色', 1, '0', '2026-05-30 15:44:54', '2026-06-09 13:45:30', 0);
INSERT INTO `sys_role` VALUES (2, '采购运营', 'PURCHASE_OP', '采购业务操作权限', 2, '0', '2026-05-30 15:44:54', '2026-05-30 15:44:54', 0);
INSERT INTO `sys_role` VALUES (3, '门店管理员', 'STORE_MGR', '门店数据查看权限', 3, '0', '2026-05-30 15:44:54', '2026-05-30 15:44:54', 0);
INSERT INTO `sys_role` VALUES (4, '供应商', 'SUPPLIER', '供应商端操作权限', 4, '0', '2026-05-30 15:44:54', '2026-05-30 15:44:54', 0);

-- ----------------------------
-- Table structure for sys_role_menu
-- ----------------------------
DROP TABLE IF EXISTS `sys_role_menu`;
CREATE TABLE `sys_role_menu`  (
  `role_id` bigint NOT NULL,
  `menu_id` bigint NOT NULL,
  PRIMARY KEY (`role_id`, `menu_id`) USING BTREE,
  INDEX `idx_menu`(`menu_id` ASC) USING BTREE,
  CONSTRAINT `sys_role_menu_ibfk_1` FOREIGN KEY (`role_id`) REFERENCES `sys_role` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT,
  CONSTRAINT `sys_role_menu_ibfk_2` FOREIGN KEY (`menu_id`) REFERENCES `sys_menu` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of sys_role_menu
-- ----------------------------
INSERT INTO `sys_role_menu` VALUES (1, 1);
INSERT INTO `sys_role_menu` VALUES (2, 1);
INSERT INTO `sys_role_menu` VALUES (1, 2);
INSERT INTO `sys_role_menu` VALUES (2, 2);
INSERT INTO `sys_role_menu` VALUES (1, 3);
INSERT INTO `sys_role_menu` VALUES (2, 3);
INSERT INTO `sys_role_menu` VALUES (1, 4);
INSERT INTO `sys_role_menu` VALUES (2, 4);
INSERT INTO `sys_role_menu` VALUES (1, 6);
INSERT INTO `sys_role_menu` VALUES (2, 6);
INSERT INTO `sys_role_menu` VALUES (1, 7);
INSERT INTO `sys_role_menu` VALUES (2, 7);
INSERT INTO `sys_role_menu` VALUES (1, 8);
INSERT INTO `sys_role_menu` VALUES (2, 8);
INSERT INTO `sys_role_menu` VALUES (1, 9);
INSERT INTO `sys_role_menu` VALUES (2, 9);
INSERT INTO `sys_role_menu` VALUES (1, 10);
INSERT INTO `sys_role_menu` VALUES (2, 10);
INSERT INTO `sys_role_menu` VALUES (1, 11);
INSERT INTO `sys_role_menu` VALUES (1, 12);
INSERT INTO `sys_role_menu` VALUES (2, 12);
INSERT INTO `sys_role_menu` VALUES (1, 13);
INSERT INTO `sys_role_menu` VALUES (2, 13);
INSERT INTO `sys_role_menu` VALUES (1, 14);
INSERT INTO `sys_role_menu` VALUES (2, 14);
INSERT INTO `sys_role_menu` VALUES (1, 15);
INSERT INTO `sys_role_menu` VALUES (1, 16);
INSERT INTO `sys_role_menu` VALUES (1, 18);
INSERT INTO `sys_role_menu` VALUES (1, 19);
INSERT INTO `sys_role_menu` VALUES (1, 20);
INSERT INTO `sys_role_menu` VALUES (1, 21);
INSERT INTO `sys_role_menu` VALUES (1, 22);
INSERT INTO `sys_role_menu` VALUES (1, 23);
INSERT INTO `sys_role_menu` VALUES (1, 24);
INSERT INTO `sys_role_menu` VALUES (1, 176);
INSERT INTO `sys_role_menu` VALUES (1, 177);
INSERT INTO `sys_role_menu` VALUES (1, 178);
INSERT INTO `sys_role_menu` VALUES (1, 7000);
INSERT INTO `sys_role_menu` VALUES (1, 7001);
INSERT INTO `sys_role_menu` VALUES (1, 1000);
INSERT INTO `sys_role_menu` VALUES (2, 7000);
INSERT INTO `sys_role_menu` VALUES (2, 7001);
INSERT INTO `sys_role_menu` VALUES (2, 1000);
-- 超级管理员：按钮动作权限（全部授予）
INSERT INTO `sys_role_menu` VALUES (1, 2001);
INSERT INTO `sys_role_menu` VALUES (1, 2002);
INSERT INTO `sys_role_menu` VALUES (1, 2003);
INSERT INTO `sys_role_menu` VALUES (1, 2004);
INSERT INTO `sys_role_menu` VALUES (1, 2005);
INSERT INTO `sys_role_menu` VALUES (1, 2006);
INSERT INTO `sys_role_menu` VALUES (1, 2007);
INSERT INTO `sys_role_menu` VALUES (1, 2008);
INSERT INTO `sys_role_menu` VALUES (1, 2009);
INSERT INTO `sys_role_menu` VALUES (1, 2010);
INSERT INTO `sys_role_menu` VALUES (1, 2011);
INSERT INTO `sys_role_menu` VALUES (1, 2012);
INSERT INTO `sys_role_menu` VALUES (1, 2013);
INSERT INTO `sys_role_menu` VALUES (1, 2014);
INSERT INTO `sys_role_menu` VALUES (1, 2015);
INSERT INTO `sys_role_menu` VALUES (1, 2016);
INSERT INTO `sys_role_menu` VALUES (1, 2017);
INSERT INTO `sys_role_menu` VALUES (1, 2018);
INSERT INTO `sys_role_menu` VALUES (1, 2019);
INSERT INTO `sys_role_menu` VALUES (1, 2020);
INSERT INTO `sys_role_menu` VALUES (1, 2021);
INSERT INTO `sys_role_menu` VALUES (1, 2022);
INSERT INTO `sys_role_menu` VALUES (1, 2023);
INSERT INTO `sys_role_menu` VALUES (1, 2024);
INSERT INTO `sys_role_menu` VALUES (1, 2025);
INSERT INTO `sys_role_menu` VALUES (1, 2026);
INSERT INTO `sys_role_menu` VALUES (1, 2027);
INSERT INTO `sys_role_menu` VALUES (1, 2028);
INSERT INTO `sys_role_menu` VALUES (1, 2029);
INSERT INTO `sys_role_menu` VALUES (1, 2030);
INSERT INTO `sys_role_menu` VALUES (1, 2031);
INSERT INTO `sys_role_menu` VALUES (1, 2032);
INSERT INTO `sys_role_menu` VALUES (1, 2033);
-- 采购运营：仅业务动作权限
INSERT INTO `sys_role_menu` VALUES (2, 2018);
INSERT INTO `sys_role_menu` VALUES (2, 2019);
INSERT INTO `sys_role_menu` VALUES (2, 2020);
INSERT INTO `sys_role_menu` VALUES (2, 2021);
INSERT INTO `sys_role_menu` VALUES (2, 2022);
INSERT INTO `sys_role_menu` VALUES (2, 2023);
INSERT INTO `sys_role_menu` VALUES (2, 2024);
INSERT INTO `sys_role_menu` VALUES (2, 2025);
INSERT INTO `sys_role_menu` VALUES (2, 2026);
INSERT INTO `sys_role_menu` VALUES (2, 2027);
INSERT INTO `sys_role_menu` VALUES (2, 2028);
INSERT INTO `sys_role_menu` VALUES (2, 2029);
INSERT INTO `sys_role_menu` VALUES (2, 2030);
INSERT INTO `sys_role_menu` VALUES (2, 2031);
INSERT INTO `sys_role_menu` VALUES (2, 2032);
INSERT INTO `sys_role_menu` VALUES (2, 2033);

-- ----------------------------
-- Table structure for sys_user
-- ----------------------------
DROP TABLE IF EXISTS `sys_user`;
CREATE TABLE `sys_user`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '用户ID',
  `username` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '用户名',
  `password` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '密码(BCrypt加密)',
  `real_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '真实姓名',
  `phone` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '手机号',
  `email` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '邮箱',
  `role_id` bigint NULL DEFAULT NULL COMMENT '角色ID',
  `status` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '0' COMMENT '状态: 0-启用 1-禁用',
  `create_time` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted` tinyint NULL DEFAULT 0 COMMENT '逻辑删除: 0-未删 1-已删',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_username`(`username` ASC, (IF(`deleted` = 0, 0, NULL))) USING BTREE,
  INDEX `idx_status`(`status` ASC) USING BTREE,
  INDEX `idx_deleted`(`deleted` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 5 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '系统用户表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of sys_user
-- ----------------------------
INSERT INTO `sys_user` VALUES (1, 'admin', '$2a$10$Bp1L2.m8qSsnmIywb5jDZuaQPJDHX.sKZg6IpN84dzRtktVOsc5Zi', '超级管理员', '***', '***', 1, '0', '2026-05-30 15:44:54', '2026-06-15 10:01:46', 0);
INSERT INTO `sys_user` VALUES (4, 'test', '$2a$10$Bp1L2.m8qSsnmIywb5jDZuaQPJDHX.sKZg6IpN84dzRtktVOsc5Zi', '张三', '***', '***', 1, '0', '2026-06-15 18:03:29', '2026-06-15 18:03:29', 0);

SET FOREIGN_KEY_CHECKS = 1;

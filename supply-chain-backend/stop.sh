#!/bin/bash
# =============================================================================
# 供应链协同采购平台 - 停止脚本
# 功能：停止并清理所有 Docker Compose 服务
# =============================================================================

set -e

# 颜色定义
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m' # 无颜色

PROJECT_DIR="$(cd "$(dirname "$0")" && pwd)"
cd "${PROJECT_DIR}"

echo -e "${YELLOW}正在停止所有服务...${NC}"

if docker compose down; then
    echo -e "${GREEN}✅ 所有服务已停止并清理${NC}"
else
    echo -e "${RED}❌ 停止服务时出现错误${NC}"
    exit 1
fi
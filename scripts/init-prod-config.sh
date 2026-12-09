#!/usr/bin/env bash
# wu-admin 后端生产外置配置（/www/server/wuadmin/config/application-prod.yml）一键初始化脚本
#
# ⚠️ 仅用于全新空库 / 首次部署。
#    本脚本会生成一套全新随机密钥；已有数据的服务器禁止执行——
#    库中手机号/邮箱、盲索引、已上传文件都是按旧密钥加密的，
#    覆盖后历史数据将永久无法解密。已有数据的服务器请从现有配置手工迁移密钥。
#
# 用法：
#   1. 以 root 执行（可通过环境变量传入口令，也可生成后再手工编辑替换占位符）：
#        WU_DB_PASSWORD='你的MySQL密码' WU_REDIS_PASSWORD='你的Redis密码' bash scripts/init-prod-config.sh
#      若 Redis 未设密码，可显式传空串：WU_REDIS_PASSWORD=''
#   2. 执行后立即离线备份生成的 application-prod.yml，切勿提交到 Git 仓库。

set -euo pipefail

CONFIG_DIR="${WU_CONFIG_DIR:-/www/server/wuadmin/config}"
TARGET="$CONFIG_DIR/application-prod.yml"
RUN_USER="${WU_RUN_USER:-www}"

if [ -f "$TARGET" ]; then
  echo "❌ $TARGET 已存在，拒绝覆盖！" >&2
  echo "   若确需重建，请先备份并手动删除旧文件后再执行。" >&2
  exit 1
fi

mkdir -p "$CONFIG_DIR"
chmod 700 "$CONFIG_DIR"

# 全新生成 256-bit 满熵随机密钥：一密钥一用途，严禁互相复用
# 注：超 16 字节的对称密钥由 SecurityCryptoProperties 自动经 SM3 归一化为 16 字节满熵密钥
MASTER_KEK="$(openssl rand -hex 32)"          # 256-bit 随机源，平台主密钥 KEK（封装数据库密钥版本材料）
CONFIG_STORAGE_KEY="$(openssl rand -hex 32)"  # 256-bit 随机源，系统配置敏感字段加密（支付私钥/云 AK/SK 等）
DB_STORAGE_KEY="$(openssl rand -hex 32)"      # 256-bit 随机源，数据库 PII 字段加密
SEARCH_INDEX_KEY="$(openssl rand -hex 32)"    # 256-bit 随机源，盲索引派生
FILE_STORAGE_KEY="$(openssl rand -hex 32)"    # 256-bit 随机源，文件落盘分块 SM4-GCM 加密
AI_MODEL_KEY="$(openssl rand -hex 32)"        # 256-bit 随机源，AI 模型 API Key 加密
SM2_KEY_VERSION="1"
SM2_PRIVATE_KEY="$(openssl rand -hex 32)"     # 64 位 Hex（1 <= d < n - 1），数字信封解密私钥，公钥自动推导
SM2_SIGN_PRIVATE_KEY="$(openssl rand -hex 32)" # 64 位 Hex，操作日志链锚专用签名私钥（签密分离）

# 注意使用 -（无冒号），允许调用方显式传 WU_REDIS_PASSWORD="" 表示空密码
DB_PASSWORD="${WU_DB_PASSWORD-<替换为生产MySQL密码>}"
REDIS_PASSWORD="${WU_REDIS_PASSWORD-<替换为生产Redis密码，无密码则留空>}"

cat > "$TARGET" <<EOF
# 生产外置覆盖配置：只覆盖需要改的项，其余沿用 jar 内配置
spring:
  datasource:
    # 数据库不在本机、或库名/账号不同时，取消注释并修改
    # url: jdbc:mysql://127.0.0.1:3306/wuadmin?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&nullCatalogMeansCurrent=true
    # username: wuadmin
    # 口令含 # : @ 空格等特殊字符时，双引号内注意转义双引号与反斜杠
    password: "${DB_PASSWORD}"
  data:
    redis:
      # Redis 未设密码时留空即可（""）
      password: "${REDIS_PASSWORD}"

app:
  security:
    crypto:
      # 警告：下面 8 把随机密钥首次部署后请立即备份，严禁在已有数据的服务器上重新生成覆盖。
      #      所有密钥一密钥一用途，生产环境严禁互相复用或使用开发演示密钥。
      master-kek: "${MASTER_KEK}"
      config-storage-key: "${CONFIG_STORAGE_KEY}"
      db-storage-key: "${DB_STORAGE_KEY}"
      search-index-key: "${SEARCH_INDEX_KEY}"
      # 字段加密开关：全新空库直接开启；基线 SQL 已含 hash 字段，存量初始数据由启动回填处理
      db-encrypt-enabled: true
      # 文件落盘加密默认开启：与上面密钥互不复用（超 16 字节自动 SM3 归一化为 16 字节）
      file-storage-key: "${FILE_STORAGE_KEY}"
      file-encrypt-enabled: true
      # AI 模型 API Key 加密专用密钥
      ai-model-key: "${AI_MODEL_KEY}"
      # SM2 密钥对（数字信封解密与日志链锚签名私钥物理分离）
      # 私钥只留在服务端，任何接口都不会下发；公钥由后端启动时自动推导，无需手填
      sm2:
        key-version: ${SM2_KEY_VERSION}
        private-key: "${SM2_PRIVATE_KEY}"
        # 日志链锚签名专用私钥，与信封解密私钥彻底分离
        sign-private-key: "${SM2_SIGN_PRIVATE_KEY}"
        sign-key-version: 1
EOF

# 后端以 www 用户（宝塔 Java 项目）运行，配置目录必须归运行用户所有，否则读不到配置
chown -R "${RUN_USER}:${RUN_USER}" "$CONFIG_DIR"
chmod 600 "$TARGET"

echo "✅ 已生成 $TARGET（全新 8 把独立满熵随机密钥，属主 ${RUN_USER}:${RUN_USER}，目录 700 / 文件 600）"
if [ "$DB_PASSWORD" = "<替换为生产MySQL密码>" ] || [ "$REDIS_PASSWORD" = "<替换为生产Redis密码，无密码则留空>" ]; then
  echo "⚠️ 口令占位符尚未替换：请编辑 $TARGET 填入真实 MySQL / Redis 口令后再启动后端"
fi
echo "⚠️ 请立即离线备份 $TARGET：密钥一旦丢失，历史密文与文件将无法解密"

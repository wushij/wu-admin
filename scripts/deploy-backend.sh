#!/bin/bash
# ===================================================================
# [wu-admin 后端自动化部署与平滑重启脚本]
# 适用环境: Linux (Ubuntu / CentOS / Debian)
# 功能: 自动编译 Maven 产物、平滑重启 JAR 服务并进行健康检查
# ===================================================================

set -e

# 固定工作目录为项目根：Spring Boot 按 file:./config/ 加载外置配置，
# 相对的是「进程工作目录」。脚本可能从任意目录被调用，这里先归位。
cd "$(dirname "$0")/.."

APP_NAME="wu-admin-backend"
# 产物名由 backend/pom.xml 的 <finalName>${project.artifactId}</finalName> 决定，
# 恒为 backend.jar，不随项目版本号变化，升级版本时无需修改此处。
JAR_PATH="backend/target/backend.jar"
LOG_DIR="data/logs"
PID_FILE="data/backend.pid"
CONFIG_FILE="config/application-prod.yml"

echo "=========================================="
echo "🚀 开始打包并部署 ${APP_NAME}..."
echo "=========================================="

# 1. 检查生产配置来源
# 方式 A（推荐）：外置 config/application-prod.yml，直接写口令与密钥的值；
# 方式 B：环境变量（WU_DB_PASSWORD / WU_REDIS_PASSWORD / WU_SECURITY_*）。
# 两者都没提供时 Spring 会在启动阶段失败，这里提前给出比堆栈更明确的提示。
if [ -f "${CONFIG_FILE}" ]; then
  echo "✅ 已找到外置配置：$(pwd)/${CONFIG_FILE}"
else
  echo "⚠️ 未找到 $(pwd)/${CONFIG_FILE}"
  echo "   将从环境变量读取口令与密钥；若环境变量也没有配置，启动会失败。"
  echo "   可执行 scripts/init-prod-config.sh 生成。"
fi
echo "ℹ️ 进程工作目录：$(pwd)（Spring 只加载该目录下 config/ 中的配置）"

mkdir -p ${LOG_DIR}

# 2. 编译打包后端
cd backend
mvn clean package -DskipTests
cd ..

if [ ! -f "${JAR_PATH}" ]; then
  echo "❌ 编译失败：未找到文件 ${JAR_PATH}"
  exit 1
fi

# 3. 停止已运行的旧进程
if [ -f "${PID_FILE}" ]; then
  OLD_PID=$(cat ${PID_FILE})
  if ps -p ${OLD_PID} > /dev/null 2>&1; then
    echo "⏱️ 正在停止旧服务 PID: ${OLD_PID}..."
    kill -15 ${OLD_PID}
    sleep 3
    if ps -p ${OLD_PID} > /dev/null 2>&1; then
      echo "⚠️ 服务未响应，执行强行终止 PID: ${OLD_PID}..."
      kill -9 ${OLD_PID}
    fi
  fi
  rm -f ${PID_FILE}
fi

# 4. 后台启动 Java JAR 服务
echo "🌟 启动 Java 后端服务..."
nohup java -Xms512m -Xmx1024m \
  -Dfile.encoding=UTF-8 \
  -Duser.timezone=GMT+8 \
  -jar ${JAR_PATH} \
  --spring.profiles.active=prod > ${LOG_DIR}/stdout.log 2>&1 &

NEW_PID=$!
echo ${NEW_PID} > ${PID_FILE}

echo "✅ 服务已启动 PID: ${NEW_PID}"
echo "📄 正在监控启动日志 (前 20 行)..."
sleep 5
tail -n 20 ${LOG_DIR}/stdout.log

#!/bin/bash

# Jinkra-ServiceSyncEnhanced 编译脚本

cd "C:\Users\duban\Desktop\A\ServerSync_Enhanced"

echo "========== Jinkra-ServiceSyncEnhanced 编译脚本 =========="
echo ""

# 清理旧的编译文件
echo "清理旧文件..."
rm -rf out/*

# 下载 Bukkit API
echo "正在下载 Spigot API..."

if [ ! -f "lib/spigot-api-1.19.jar" ]; then
    mkdir -p lib
    cd lib
    # 使用 Maven 中央仓库下载（如果本地没有的话需要另外下载）
    # curl -o spigot-api-1.19.jar https://hub.spigotmc.org/nexus/content/repositories/snapshots/org/spigotmc/spigot-api/1.19/spigot-api-1.19.jar
    cd ..
fi

# 编译
echo "开始编译..."

javac -d out \
    -cp "lib/*" \
    -encoding UTF-8 \
    -source 1.8 -target 1.8 \
    $(find src -name "*.java")

if [ $? -ne 0 ]; then
    echo "编译失败！"
    exit 1
fi

echo "编译成功！"

# 复制资源文件
echo "复制资源文件..."
cp plugin.yml out/
cp config.yml out/

# 打包 JAR
echo "正在打包 JAR..."

mkdir -p dist

cd out

jar cf ../dist/Jinkra-ServiceSyncEnhanced-2.0.0.jar *

cd ..

echo ""
echo "========== 编译完成 =========="
echo "输出文件: dist/Jinkra-ServiceSyncEnhanced-2.0.0.jar"
echo ""

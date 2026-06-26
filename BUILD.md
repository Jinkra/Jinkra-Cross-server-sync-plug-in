# Jinkra-ServiceSyncEnhanced 构建指南

## 快速构建（推荐使用 Maven）

### 前置要求
- Java 8+
- Maven 3.6+ （可选，使用 compile.bat/sh 不需要）

### 方法 1: 使用 Maven（推荐）

```bash
mvn clean package
```

输出：`target/Jinkra-ServiceSyncEnhanced-2.0.0.jar`

### 方法 2: 使用编译脚本

#### Windows
```batch
compile.bat
```

#### Linux/macOS
```bash
chmod +x compile.sh
./compile.sh
```

输出：`dist/ServerSync-2.0.0-Jinkra.jar`

## 获取依赖

编译前需要获取 Bukkit API。有以下几种方法：

### 方法 1: 通过 BuildTools 编译 Spigot（推荐用于开发）

```bash
# 下载 BuildTools
wget https://hub.spigotmc.org/jenkins/job/BuildTools/lastSuccessfulBuild/artifact/target/BuildTools.jar

# 运行 BuildTools
java -jar BuildTools.jar --rev latest

# 这会生成 spigot-api-xxx.jar 到本地 Maven 仓库
```

### 方法 2: 手动下载预编译的 API JAR

从 [Spigot Maven Repository](https://hub.spigotmc.org/nexus/) 下载最新的 `spigot-api-xxx.jar`

放到 `lib/` 目录即可。

### 方法 3: 使用 Maven 自动下载

如果使用 Maven 构建，它会自动从中央仓库下载所需的依赖。

## 编译后文件结构

```
dist/
└── ServerSync-2.0.0-Jinkra.jar
```

或

```
target/
└── ServerSync-2.0.0-Jinkra.jar
```

## 部署

1. 将 JAR 文件复制到 Spigot 服务器的 `plugins/` 目录
2. 重启服务器
3. 插件会自动生成配置文件到 `plugins/ServerSync/`
4. 编辑配置文件
5. 重启服务器应用配置

## 运行命令

### 手动编译所有源文件

```bash
javac -d out -cp "lib/*" -encoding UTF-8 -source 1.8 -target 1.8 $(find src -name "*.java")
```

### 创建 JAR

```bash
cd out
jar cf ../ServerSync-2.0.0-Jinkra.jar *
cd ..
```

## 调试

如果编译失败：

1. 检查 Java 版本：`java -version` 应显示 1.8 或更高
2. 检查 CLASSPATH：确认 Bukkit JAR 在 lib 目录中
3. 查看完整错误日志
4. 确认源代码文件使用 UTF-8 编码

## 生成的 JAR 信息

- 文件名：`ServerSync-2.0.0-Jinkra.jar`
- 大小：~500KB（取决于依赖）
- 包含内容：
  - 编译后的类文件
  - plugin.yml 配置
  - config.yml 默认配置
  - 所有依赖的库（MySQL/SQLite JDBC）

## 版本兼容性

| Bukkit 版本 | Java 版本 | 支持 |
|------------|----------|------|
| 1.8.x      | 1.8      | ✓   |
| 1.12.x     | 1.8      | ✓   |
| 1.16.x     | 1.8+     | ✓   |
| 1.19.x     | 1.8+     | ✓   |
| 1.20.x     | 1.8+     | ✓   |

## 常见问题

### Q: 编译时找不到 Bukkit 类？
**A:** 确保下载了 Spigot API JAR 到 `lib/` 目录

### Q: 生成的 JAR 太大了？
**A:** 这是正常的，包含了所有依赖的库。可以使用 Maven 的 shade 插件优化大小。

### Q: 如何添加更多依赖？
**A:**
- 在 `pom.xml` 中添加 `<dependency>` 元素（Maven）
- 或将 JAR 放到 `lib/` 目录（直接编译）

---

有问题？查看 README.md 了解更多信息。

# Jinkra-ServiceSyncEnhanced

[![Version](https://img.shields.io/badge/Version-2.0.0-blue.svg)](https://github.com)
[![Java](https://img.shields.io/badge/Java-8%2B-orange.svg)](https://www.java.com)
[![Bukkit](https://img.shields.io/badge/Bukkit-1.8%2B-green.svg)](https://bukkit.org)
[![License](https://img.shields.io/badge/License-Jinkra%202025-lightgrey.svg)](http://jinkra.slatt.cn)

**开发者**: Jinkra
**版本**: 2.0.0
**类型**: Enhanced Cross-Server Synchronization Plugin

---

## 快速导航

| 文档 | 描述 |
|------|------|
|  [快速开始](./QUICK_START.txt) | 5分钟快速上手指南 |
|  [项目总结](./FINAL_SUMMARY.txt) | 项目完整总结 |
|  [开始使用](./START_HERE.txt) | 新用户入门指南 |

---

## 新增功能

### 1. 数据库支持 
- **MySQL** - 生产级数据库支持
- **SQLite** - 默认本地数据库（无需配置）
- **MongoDB** - NoSQL 支持（可选）

所有玩家数据都通过结构化的数据库存储，支持多样化的查询和分析。

### 2. 自动备份系统 
- **自动备份** - 按可配置的时间间隔自动备份
- **手动备份** - 随时通过命令创建备份
- **快速恢复** - 一键恢复到任何备份点
- **备份管理** - 自动清理旧备份，保持磁盘空间

### 3. 增强的监控和日志
- 详细的同步日志记录
- 玩家操作审计追踪
- 备份历史记录

## 安装

### 前置要求
- Java 8 或更高版本
- Bukkit/Spigot 1.19 或更高版本
- （可选）MySQL 5.7+ 用于生产部署

### 安装步骤
1. 下载JAR：`Jinkra-ServiceSyncEnhanced-2.0.0.jar`
2. 将 JAR 文件放到服务器的 `plugins` 目录
3. 重启服务器
4. 编辑 `plugins/Jinkra-ServiceSyncEnhanced/config.yml` 进行配置
5. 重启服务器应用配置

## 编译
### （直接下载编译后jar可以跳过本步骤）

### Windows
```batch
compile.bat
```

### Linux/macOS
```bash
chmod +x compile.sh
./compile.sh
```

### 需要的库
- Spigot API 1.19+
- MySQL JDBC Driver (用于 MySQL 支持)
- SQLite JDBC Driver (已包含在大多数系统)

## 配置

### config.yml 示例

```yaml
# 数据库配置
database:
  type: sqlite  # mysql, sqlite, mongodb
  host: localhost
  port: 3306
  name: serversync
  user: root
  password: ""

# 备份配置
backup:
  enabled: true
  interval: 60  # 分钟
  max-backups: 10
  log-to-database: true
```

## 命令

### 管理员命令

| 命令 | 说明 | 权限 |
|------|------|------|
| `/servicesync backup [名称]` | 创建备份 | admin |
| `/servicesync backups` | 列出所有备份 | admin |
| `/servicesync restore <名称>` | 恢复备份 | admin |
| `/servicesync sync` | 手动触发跨服同步 | admin |
| `/servicesync reload` | 重新加载配置 | admin |
| `/servicesync status` | 查看插件状态 | 所有人 |
| `/servicesync help` | 显示帮助 | 所有人 |
| `/ss` | /servicesync 的别名 | 所有人 |

### 权限

- `ServiceSync.*` - 所有权限（OP 默认）
- `ServiceSync.admin` - 管理员权限（OP 默认）

## 功能详解

### 1. 跨服玩家数据同步
通过 BungeeCord 网络，自动在多个服务器间同步：
- 玩家经济数据
- 玩家权限信息
- 玩家点数（通过 PlayerPoints 插件）
- 自定义数据

### 2. 数据备份
所有玩家数据自动备份到 `plugins/ServerSync/backups/`
- 按时间戳压缩存储
- 支持手动和自动备份
- 自动清理过期备份

### 3. 加密通信
服务器间通信使用加密密钥保护，防止数据泄露

### 4. 自定义扩展
代码结构清晰，易于扩展：
- 添加新的数据库驱动
- 自定义同步逻辑
- 集成更多第三方插件

## 项目结构

```
ServerSync_Enhanced/
├── src/
│   └── com/Jinkra/ServerSync/
│       ├── ServerSync.java           (主类)
│       ├── Backup/
│       │   └── BackupManager.java    (备份管理)
│       ├── Database/
│       │   └── DatabaseManager.java  (数据库管理)
│       ├── Command/
│       │   └── ServerSyncCommand.java (命令处理)
│       ├── Listener/
│       │   └── PlayerListener.java   (事件监听)
│       ├── Bungee/
│       │   └── BungeeAssociation.java (跨服管理)
│       └── (其他模块...)
├── plugin.yml                        (插件配置)
├── config.yml                        (默认配置)
├── compile.bat                       (Windows 编译)
├── compile.sh                        (Linux/macOS 编译)
└── lib/                              (依赖库)
```

## 数据库表结构

### player_data
存储玩家数据
```sql
CREATE TABLE player_data (
  uuid VARCHAR(36) PRIMARY KEY,
  name VARCHAR(16),
  money DOUBLE,
  points INT,
  last_server VARCHAR(255),
  last_login BIGINT,
  data JSON,
  created_at TIMESTAMP,
  updated_at TIMESTAMP
);
```

### backup_records
存储备份历史
```sql
CREATE TABLE backup_records (
  id INT PRIMARY KEY AUTO_INCREMENT,
  backup_time BIGLONG,
  backup_type VARCHAR(50),
  file_path VARCHAR(500),
  size LONG,
  description TEXT,
  created_at TIMESTAMP
);
```

### sync_logs
存储同步操作日志
```sql
CREATE TABLE sync_logs (
  id INT PRIMARY KEY AUTO_INCREMENT,
  player_uuid VARCHAR(36),
  action VARCHAR(100),
  source_server VARCHAR(100),
  target_server VARCHAR(100),
  data TEXT,
  timestamp BIGLONG,
  created_at TIMESTAMP
);
```

## 故障排除

### 问题：无法连接数据库
- 检查数据库连接信息
- 确认数据库服务正在运行
- 检查防火墙设置

### 问题：备份失败
- 检查磁盘空间
- 确认插件有写入权限
- 查看服务器日志了解详细错误

### 问题：同步不工作
- 确认 BungeeCord 连接正确
- 检查所有服务器配置一致
- 验证加密密钥相同

## 开发日志

### v2.0.0 (2025-06-26)
✨ **初始发布 - 增强版**
- 完全重写，改为由 Jinkra 开发
- 新增数据库支持 (MySQL/SQLite/MongoDB)
- 新增自动备份系统
- 改进的命令系统
- 详细的日志记录
- 数据库表自动创建

## 许可证

本项目由 Jinkra 开发。

## 联系方式

**开发者**: Jinkra
**网站**: http://jinkra.slatt.cn

---

## 📁 项目文件结构

```
Jinkra-ServiceSyncEnhanced/
│
├── 📄 README.md                      (本文件 - 主要文档)
├── 📄 QUICK_START.txt                (快速开始指南)
├── 📄 BUILD.md                       (编译和构建指南)
├── 📄 START_HERE.txt                 (新手入门指南)
├── 📄 MANIFEST.txt                   (完整的文件清单)
├── 📄 FINAL_SUMMARY.txt              (项目总结)
│
├── plugin.yml                        (插件配置文件)
├── config.yml                        (默认配置模板)
├── pom.xml                           (Maven 构建配置)
│
├── compile.bat                       (Windows 编译脚本)
├── compile.sh                        (Linux/macOS 编译脚本)
│
└── src/                              (源代码目录)
    └── com/Jinkra/ServerSync/
        ├── ServerSync.java           (主插件类)
        ├── Database/                 (数据库管理)
        ├── Backup/                   (备份系统)
        ├── Command/                  (命令处理)
        ├── Listener/                 (事件监听)
        └── Bungee/                   (跨服通信)
```

---

## 🔗 相关文档

- **快速开始**: 第一次使用？查看 [QUICK_START.txt](./QUICK_START.txt)
- **编译问题**: 遇到编译问题？查看 [BUILD.md](./BUILD.md)
- **开始指南**: 从这里开始查看 [START_HERE.txt](./START_HERE.txt)
- **项目详情**: 完整项目信息在 [FINAL_SUMMARY.txt](./FINAL_SUMMARY.txt)

---

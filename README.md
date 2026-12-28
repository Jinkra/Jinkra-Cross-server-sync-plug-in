# Jinkra-ServiceSyncEnhanced

让多个子服共用同一份玩家数据，并提供备份和恢复。支持 BungeeCord 和 Velocity，插件只装在子服上，代理端不用装。

## 同步哪些内容

| 内容 | 默认 |
|---|---|
| 背包、盔甲、副手 | 开 |
| 末影箱 | 开 |
| 经验 | 开 |
| 血量、饱食度 | 开 |
| 药水效果 | 开 |
| 游戏模式 | 关 |
| Vault 经济余额 | 关 |
| PlayerPoints 点数 | 关 |

不同步位置、进度（成就）、统计和权限。权限请用 LuckPerms 自带的数据库共享。

经济或点数插件自己已经共用一个数据库时，不要再打开这里的开关。

## 安装

需要 Spigot 或 Paper 1.16.5 以上，推荐 Paper。所有子服最好是同一个 Minecraft 版本。

1. 从 [Releases](../../releases) 下载 jar，放进**每个子服**的 `plugins/` 文件夹，启动一次后停服。
2. 准备一个 MySQL 或 MariaDB 数据库：

   ```sql
   CREATE DATABASE serversync;
   ```

3. 在每个子服的 `plugins/Jinkra-ServiceSyncEnhanced/config.yml` 填同一个数据库，`server-name` 各填各的：

   ```yaml
   server-name: '生存服'
   database:
     type: mysql
     host: 127.0.0.1
     port: 3306
     name: serversync
     user: 用户名
     password: "密码"
   ```

4. 启动所有子服。控制台出现“已启用，子服名: 生存服，数据库: MySQL”就可以用了。

只有一个服务器、只想要备份功能时，保持默认的 `sqlite` 即可，不用改配置。几个子服在同一台电脑上时，也可以让 `database.file` 指向同一个绝对路径来同步。

### 已经开了一段时间的服务器

每名玩家以装好插件后**第一次进入的子服**的数据为准。他再进入其他子服时，那里原有的物品会被替换，替换前会自动存成名为 `first-玩家名-时间` 的备份。需要找回时执行：

```
/ss restore first-玩家名-时间
```

## 命令

`/ss` 是 `/servicesync` 的别名。

| 命令 | 作用 | 权限 |
|---|---|---|
| `/ss status` | 查看插件状态 | 所有人 |
| `/ss sync` | 立即保存本服在线玩家 | `ServiceSync.admin` |
| `/ss backup [名称]` | 创建备份 | `ServiceSync.admin` |
| `/ss backups` | 列出备份 | `ServiceSync.admin` |
| `/ss restore <备份名>` | 恢复备份里的全部玩家 | `ServiceSync.admin` |
| `/ss restore <备份名> <玩家>` | 只恢复一名玩家 | `ServiceSync.admin` |
| `/ss reload` | 重新加载配置 | `ServiceSync.admin` |

`ServiceSync.admin` 默认 OP 拥有。

## 备份与恢复

- 备份包含数据库里**所有玩家**的数据，存放在执行备份的那台子服的 `plugins/Jinkra-ServiceSyncEnhanced/backups/`。
- 其他子服的在线玩家按最近一次定时保存的数据备份，最多相差 `sync.interval` 秒。
- 恢复会自动对所有子服生效：在线玩家几秒内生效，离线玩家下次进服时生效。
- 每次恢复前会自动备份当前数据，名字以 `before-restore-` 开头，恢复错了可以再恢复回来。
- 自动清理只删除自动备份，不会删手动备份。
- 多个子服共用数据库时，自动备份只开一台就够。

## 怎样防止丢物品和刷物品

- 同一时间只有一个子服能使用一名玩家的数据。切服时，新子服会等旧子服保存完再加载。
- 加载完成前玩家不能移动、捡丢物品、打开容器或使用命令，通常不到一秒。登录插件的命令可以在 `sync.allowed-commands` 里放行。
- 子服崩溃后，约 30 秒内其他子服会接管，数据回到最近一次定时保存。
- 数据库中断时，新玩家不能进服；已退出玩家的数据先存到本地，恢复后自动补写。
- 物品无法识别时（例如新版本的物品进入旧版本子服），玩家会被请出，数据库里的数据不变。

## 常见问题

**提示“你的数据仍在子服某某使用”**

同一个账号还在另一个子服，或那个子服刚刚崩溃。等 30 秒再进。

**控制台提示无法连接数据库，玩家进不来**

这是有意的保护，避免没有同步的进度之后被覆盖。检查 `config.yml` 的数据库信息，然后重启服务器。

**出现名为 `conflict-` 的备份**

说明数据库长时间中断后，某名玩家的数据已被其他子服接管，旧数据没有写入，另存成了备份。确认需要时再恢复。

## 构建

需要 JDK 8 或更高版本和 Maven：

```bash
mvn package
```

成品在 `target/Jinkra-ServiceSyncEnhanced-<版本>.jar`。

## 更新日志

### 2.1.0

- 修复插件启用时报错、无法运行的问题。
- 实现玩家数据的跨服同步，加入防重复加载和防覆盖的保护。
- 重做备份和恢复：现在备份的是玩家数据，支持只恢复一名玩家。
- 权限名统一为 `ServiceSync.admin`。
- 移除没有实现的 MongoDB 选项和“加密密钥”。数据库在其他机器上时，请在 `database.options` 里启用 SSL。

### 2.0.0

- 初始版本。

## 说明

由 Jinkra 开发。加载锁和进服冻结的思路参考了 [HuskSync](https://github.com/WiIIiam278/HuskSync)，没有使用它的代码。

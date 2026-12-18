# ServerInfo — 服务器状态与硬件信息（Paper 1.20.1）

`/server` 查看服务器状态：TPS、内存、世界、在线玩家、插件列表、运行时长；
`/servergui` 打开箱子菜单版面板，硬件信息（CPU 型号、内存、磁盘）单独一页。

- **服务端**：Paper 1.20.1（`api-version: 1.20`）
- **构建**：Maven，产物 `target/ServerInfo-1.0.1.jar`
- **前置**：无

---

## 指令

### `/server`

| 子命令 | 说明 |
|---|---|
| `status` | 总览（TPS + 内存 + 玩家数 + 运行时长） |
| `tps` | 最近 1/5/15 分钟的 TPS 与 MSPT |
| `memory` | 堆占用、已用/最大、GC 情况 |
| `hardware` | CPU 型号/厂商/核心数、系统内存、磁盘 |
| `worlds` | 各世界的区块数、实体数、玩家数 |
| `players` | 在线玩家列表与延迟 |
| `plugins` | 已加载插件列表 |
| `uptime` | 运行时长 |
| `info` | 版本信息 |
| `lang` | 切换语言 |
| `reload` | 重载配置 |

别名：`/serverinfo`、`/sinfo`、`/sinf`；子命令还有各自的简写（`st`、`tick`、`mem`、`hw`、`pl` …）。

### `/servergui [分类]`

打开箱子菜单版面板；带分类名则直接跳到那一页。别名：`/sgui`、`/servermenu`、`/smenu`、`/serverpanel`。

---

## 权限

| 节点 | 默认 | 说明 |
|---|---|---|
| `serverinfo.*` | op | 全部权限 |
| `serverinfo.use` | true | 基础状态查询 |
| `serverinfo.gui` | true | 打开箱子菜单 |
| `serverinfo.hardware` | op | 硬件信息 |
| `serverinfo.playerip` | op | 查看玩家 IP |
| `serverinfo.reload` | op | 重载 |

---

## 实现要点

- `HardwareInfo` 是跨平台读取：Windows 走 `Win32_Processor`（经 `powershell`/`wmic` 兜底），
  Linux 解析 `/proc/cpuinfo` 与 `/proc/meminfo`，macOS 用 `sysctl`；结果全部缓存，避免每次查询都启动子进程。
- `HardwareSampler` 定时采样 CPU 占用（两次 `/proc/stat` 或 `Get-Counter` 的差值），
  磁盘用量走 `FileStore`。
- `ServerStats` 用 Paper 的 `Bukkit.getTPS()` 与 `getAverageTickTime()`，附带各世界的区块/实体计数。
- `MenuManager` + `MenuType` 把每类信息渲染成一页箱子菜单，`MenuAction` 描述点击行为。

---

## 参考项目

本插件为原创实现。功能与呈现方式参考：

- [Spark](https://github.com/lucko/spark) — TPS/MSPT 采样与 `/tps` 输出的表达方式。
- [EssentialsX](https://essentialsx.net/) — `/tps`、`/memory` 等基础状态指令的语义。
- [Plan](https://github.com/plan-player-analytics/Plan) — 硬件与运行时长信息的组织。
- [Oshi](https://github.com/oshi/oshi) — 跨平台硬件读取的思路（本插件未引入该依赖，自行实现了最小子集）。

工作区内配套项目：

- [Guide](https://github.com/Lite-Galaxy3309/Guide) — `ServerInfoHook` 把本插件挂进 `/guide` 便民菜单。
- [EntityCleaner](https://github.com/Lite-Galaxy3309/EntityCleaner) — 性能监控部分互通。

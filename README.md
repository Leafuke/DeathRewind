# Death Rewind

Death Rewind 是 MineBackup 的死亡回溯附属模组。它会在正常游玩期间定时请求
MineBackup 创建检查点，并在单人玩家和 LAN 房主的死亡界面提供一键回溯入口。

完整的安装、检查点、死亡界面回溯和配置说明见 [FolderRewind Minecraft 文档中的 Death Rewind 页面](https://folderrewind.top/docs/guides/minecraft/death-rewind)。

本文对应 `2.2.0`。所有世界操作均由 MineBackup API v2 统一协调。

## 支持范围

| 目标 | Minecraft | 加载器依赖 | Java |
| --- | --- | --- | ---: |
| Fabric 26.1 | 26.1～26.1.2 | Fabric Loader 0.18.4+、Fabric API | 25 |
| Fabric 26.2 | 26.2 | Fabric Loader 0.19.3+、Fabric API | 25 |
| Fabric 26.4 | 26.4 | Fabric Loader 0.20.1+、Fabric API 0.169.3+26.4 或更新的 26.4 构建 | 25 |
| NeoForge 1.21 | 1.21～1.21.8 | NeoForge 21.0.167+ | 21 |
| Forge 1.20 | 1.20～1.20.4 | Forge 46+ | 17 |

Fabric 26.4 需要对应目标的 MineBackup-Mod 4.0.1 或更新版本。其余目标需要对应的 MineBackup-Mod 4.0.0 或更新版本。定时检查点和死亡回溯适用于单人世界与 LAN 房主。

## 安装

1. 在 MineBackup 桌面程序中绑定存档，或在 FolderRewind 中通过 MineRewind 配置存档。
2. 安装对应加载器和上表中的依赖。在托管世界的游戏实例中，将对应的 MineBackup-Mod 和 Death Rewind JAR 放入 `mods`。
3. 进入单人世界。首次启动会生成 `config/death-rewind.json`。

## 工作方式

### 定时检查点

Death Rewind 按集成服务器实际运行的 Tick 计算间隔。世界停止 Tick、手动暂停、检查点执行中或房主死亡等待重生时，计时暂停。房主活着且世界正常运行时，LAN 来访者死亡期间照常计时。`/dr resume` 只解除手动暂停，房主仍然死亡或检查点正在执行时，计时继续等待。

达到间隔后，DR 通过 MineBackup API v2 为当前世界请求一次备份，并传递配置中的完整/
增量模式与压缩参数。同一时间最多存在一个 Death Rewind 检查点请求。MineBackup 忙碌、后端失败或请求异常后，下一次尝试等待一个完整周期。

Death Rewind 的定时器与 MineBackup 的 `/mb auto` 是独立计划。MineBackup 的世界操作门负责协调同一世界的操作。

### 死亡回溯

死亡界面的“回溯到最新备份”按钮遵守原版 20 Tick 防误触延迟。可用条件如下。

- 当前客户端是本机集成服务器的房主。
- MineBackup 报告当前世界可操作且空闲。
- 当前界面可以提交一次新的回溯。

点击后立即请求 MineBackup 解析当前后端的最新恢复目标。使用 FolderRewind 时，目标是活动分支的唯一尖端版本，可来自 Death Rewind、JEA、自动任务或手动备份。

回溯使用 MineBackup 的默认反馈，保存、退出、恢复与重进也由 MineBackup 负责。请求被拒绝、失败或取消时，Death Rewind 会解除 `forceDeathRewind` 对原版按钮的限制。

结果未确认时，原版按钮恢复可用。若已取得原后端和操作号，Death Rewind 会进行有限次数的只读复查，也可用“查看回溯结果”查询同一个操作。确认恢复失败且回溯重新可用后，玩家可以主动再发起一次回溯。

### 归档保留

Death Rewind 检查点、JEA 快照和普通 MineBackup/FolderRewind 备份共用绑定项目的保留策略。首次检查点前可先创建一次普通备份。需要更早的进度时，请在备份历史中选择目标版本。

## 指令

在集成服务器上，房主、拥有操作员权限等级 2 或更高的玩家和控制台可使用以下指令。

| 指令 | 行为 |
| --- | --- |
| `/dr status` | 查看检查点状态、间隔和计时 |
| `/dr pause` | 暂停本次会话的定时检查点 |
| `/dr resume` | 解除本次会话的手动暂停 |
| `/dr interval <分钟>` | 将本次会话的间隔设为 1～1440 分钟并重置计时 |

## 配置

默认的 `config/death-rewind.json`：

```json
{
  "schemaVersion": 1,
  "enabled": true,
  "intervalMinutes": 5,
  "showBackupInfo": true,
  "forceDeathRewind": false,
  "backup": {
    "mode": "incremental",
    "compressionMethod": "zstd",
    "compressionLevel": 6
  }
}
```

- `enabled`：是否为新服务器会话启用 DR。
- `intervalMinutes`：检查点间隔，范围为 1～1440 分钟。
- `showBackupInfo` 控制定时检查点的聊天反馈。死亡回溯使用 MineBackup 的默认反馈。
- `forceDeathRewind`：回溯可用或已经提交时禁用原版死亡按钮。MineBackup 忙碌、
  不可用或恢复失败时会自动安全解锁。
- `backup.mode`：`full` 或 `incremental`。
- `backup.compressionMethod`：`LZMA2`、`Deflate`、`BZip2` 或 `zstd`。
- `backup.compressionLevel`：`zstd` 为 1～22，`BZip2` 为 1～9，其余算法为 0～9。

配置只在服务器会话启动时读取，修改后需要退出并重新进入世界。无效 JSON、错误字段
类型、未知枚举或越界数值会使 DR 在本次会话中禁用；原文件会保持不变，具体原因会写入
日志。

当前版本从 `death-rewind.json` 读取配置。使用旧版 `deathrewind.properties` 的玩家可以把所需设置填入新配置。

## 开发构建

从表中的目标目录运行该目标自带的 Gradle wrapper，并使用对应的 JDK。`-PminebackupDir` 指向满足上表支持范围和版本要求的同目标 MineBackup-Mod 源码。以下是 Fabric 26.2 示例。

```powershell
Set-Location Fabric/Fabric-26.2
.\gradlew.bat clean build --warning-mode all `
  -PminebackupDir="D:\path\to\MineBackup-Mod\Fabric\Fabric-26.2"
```

# SilkAgent Android Ops Skill (`silk-android-ops`)

适用于 Android 本机终端（Root / Shizuku / 普通 Shell）的运维巡检与故障排查技能包。

## 安全守则
1. **绝不动系统分区**：只操作用户层目录与目标应用缓存。
2. **只读探针先行**：优先使用 `df -h`、`free -m`、`top -n 1 -b`、`dumpsys battery`、`pm list packages` 收集信息。
3. **写操作需确认并附回滚方案**。

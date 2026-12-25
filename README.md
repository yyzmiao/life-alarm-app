# LifeAlarm — 强提醒 Android App（ColorOS + Thanox 专版）

包名：`top.yyzmiao.lifealarm`（Kotlin，minSdk 26 / targetSdk 35）

## 为什么比普通 TG 通知稳得多
1. **硬件级精确闹钟（`AlarmManager.setAlarmClock`）**  
   在 Android Doze、ColorOS 省电策略中享有系统级闹钟最高豁免权，状态栏直接显示闹钟图标，熄屏深度休眠也会准点拉起。
2. **Direct Boot 保护存储（`createDeviceProtectedStorageContext`）**  
   闹钟队列保存在加密解锁前可读区，重启手机**未输密码前**即可自动重注册所有闹钟。
3. **锁屏全屏强拉起 + 绕过静音/免打扰**  
   `AlarmRingingActivity`（`setShowWhenLocked` + `setTurnScreenOn` + `FLAG_KEEP_SCREEN_ON`）+ `AlarmRingService`（`USAGE_ALARM` 独立闹钟音频流 + 音量 0.25 → 1.0 渐强爬坡 + 持续波形震动 + 5/10 分钟贪睡）。
4. **多重自愈恢复**  
   - `KeepAliveService`（`START_STICKY` 前景服务 + `onTaskRemoved` 重拉）
   - `BootReceiver`（监听开机、Direct Boot、覆盖安装、改时间/时区、精确闹钟权限变更）
   - `SyncReceiver`（`setAndAllowWhileIdle` 每 15 分钟静默同步，本地全离线缓存，断网照样响）
5. **内置保活体检 & 一键复制 Thanox 规则**  
   App 内直接跳转忽略电池优化、精确闹钟、悬浮窗、全屏通知（Android 14+）、应用详情页。

## 编译 APK（零占用 2G VPS 内存）
仓库已附带 `.github/workflows/build-apk.yml`：
```bash
git init && git add . && git commit -m "feat: initial LifeAlarm app"
git remote add origin git@github.com:yyzmiao/life-alarm-app.git
git push -u origin main
```
推上去后打开 GitHub → Actions → 下载产物 **`LifeAlarm-debug-apk`** 即可直接安装。

## 装机后必做配置（ColorOS + Thanox）
1. 打开 App 点 **「保活体检」**，依次把 5 项权限全点亮；
2. 点 **「复制Thanox规则」**，在 Thanox 里把 `top.yyzmiao.lifealarm` 加入：
   - 后台启动 / 关联启动 & 自启动：允许
   - 后台保护 / 一键清理白名单：加入
   - 熄屏清理：排除
   - 待机桶 / 乖巧模式：活跃 / 不限制
   - 移出「唤醒锁限制」和「闹钟对齐限制」
3. 点 **「10秒锁屏测试」** 立刻锁屏验证亮屏、震动、响铃。

## 对接服务器 `定时提醒.md`（可选）
Companion 脚本位于 `server-bridge/sync_bridge.py`（零第三方依赖），启动后通过 Nginx 反代或内网提供 `GET /api/alarms`，在 App 点 **「同步配置」** 填入 URL 与 Bearer Token 即可每 15 分钟自动拉取 Obsidian `定时提醒.md` 中所有未完成提醒。

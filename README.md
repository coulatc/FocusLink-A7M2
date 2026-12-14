# 光屿 · FocusLink 4.0-beta9

[下载 4.0-beta9 测试版](https://github.com/coulatc/FocusLink-A7M2/releases/download/v4.0-beta9/FocusLink.apk) · [测试版说明与校验值](https://github.com/coulatc/FocusLink-A7M2/releases/tag/v4.0-beta9) · [下载稳定版](https://github.com/coulatc/FocusLink-A7M2/releases/latest/download/FocusLink.apk)

USB 功能随 4.0 测试版提供，公开的 3.6 版仅支持无线连接。

光屿 NFC 是面向 Sony α7 II（ILCE-7M2）的非官方 Android 应用，支持 NFC 一碰连接、实时取景、触摸对焦、间隔拍摄、包围曝光和相册批量导入。最低支持 Android 10，主要在 Android 17 上测试。

> **安装前请注意**　为了响应相机 NFC 标签指定的应用 ID，光屿 NFC 使用 `com.sony.playmemories.mobile`。它与索尼官方 Imaging Edge Mobile 无法共存，也无法相互覆盖。请先确认是否需要保留官方应用及其本地数据。此版本使用项目本地测试签名。

独立实现的 Sony ILCE-7M2 Android 客户端。Vue 3 随包离线运行，Java 负责网络绑定、Android Keystore、Camera Remote API、DLNA ContentDirectory 与 MediaStore。没有打包索尼原应用代码、图标或资源。

## USB 联机拍摄（测试版）

1. 在 α7 II 的「设置 → USB 连接」选择「电脑遥控」（PC Remote）。使用支持数据传输的 Micro-USB 线接到支持 USB 主机模式的手机。部分手机需要先开启 OTG。
2. 在光屿首页选择「自动」或「USB」，点击设备卡片，允许访问相机。也可以在 Android 插入设备的提示里选择始终使用光屿，之后连接电脑遥控模式的机身会自动打开取景。NFC 仍走无线连接。
3. 进入取景后可查看电量、光圈、快门、ISO 等信息，用手机快门拍摄，或按机身快门。照片格式由机身设置决定。

**相机可能只把照片传到手机。** 拍摄后保持应用在前台，等接收结束，确认文件已存入手机 `Pictures/FocusLink` 后再断开。RAW + JPEG 模式下每次拍摄会传输两个文件，部分相册可能只展示 JPEG。若长时间通信中断，请先确认没有文件正在传输，再拔线、重启相机并重新连接。

USB 模式可在竖屏菜单和横屏刻度调节光圈、快门、ISO、曝光补偿和白平衡。已在 M 档和自动 ISO 下实测这五项。具体可用性取决于模式、镜头和机身设置。光圈和快门按目标档位差发送跨档指令。USB 静态照片 ISO 仅列出机身上报的 AUTO 与 50–25600 内的标准档位。USB 曝光补偿选择范围为 −5 至 +5 EV（1/3 EV 步长）。ISO 和曝光补偿由应用连续逐档调整并回读校正。在 M 档需使用 ISO AUTO。白平衡直接写入目标值，均以机身回读为准，优先使用机身提供的光圈列表。机身仅返回通用范围时，首次默认 F1.8–F16，沿用最近一次检测的限位。换镜头后请在 A 或 M 档点「相机参数 → 检测光圈范围」，应用会调到两端再恢复原值。检测期间请保持连接、暂停拍摄。USB 下推荐使用 AF-S。轻点取景框触发机身当前区域自动对焦，收到合焦状态后自动松开。需要保持半按时使用「半按对焦」，拍照或点「解除半按」后松开。A7M2 的 USB 接口没有上报移动对焦点的能力。AF-S 自由点 M 实测移动指令虽返回成功，机身方框仍在原位。请在机身上移动自由点，指定对焦坐标、包围曝光和浏览存储卡照片请使用 Wi-Fi。测试设备为 Android 17 RMX6699 与 ILCE-7M2。协议参考 [ColorLink-A7M2 实测报告](https://github.com/accten/ColorLink-A7M2/blob/main/docs/compatibility-report.md) 和 [Sony USB 连接设置](https://helpguide.sony.net/ilc/1450/v1/zh-cn/contents/TP0000244413.html)。

## 外观与取景菜单

首页右上角进入「设置 → 外观」，点击预览卡即可切换 Dark、Light、OLED 纯黑或Material Design。选中 Material Design 后可点选鸢尾紫、湖蓝、青碧、苔绿、琥珀或玫瑰，还可点「手动选色」调节红绿蓝滑条或输入六位十六进制色值。选择「跟随系统」可开启自动配色。手选颜色搭配浅色界面。自动模式同步系统深浅模式，Android 12 及以上还读取系统强调色和中性色，回到应用时刷新。默认使用 Dark。关闭图片背景后，OLED 页面底色为纯黑。

四套主题均可叠加图片背景。选图后，单指拖动、双指缩放，白框内是最终显示范围。点「重置」恢复居中，点「取消」或系统返回保留旧背景。确认「使用图片」后，应用在本机私有目录保存裁剪后的 JPEG，最长边不超过 2400 像素，不修改原图。可实时调节不透明度、亮度和模糊程度，松手保存。「重置效果」恢复默认参数，关闭开关保留图片，「移除图片」仅删除应用内副本。取景画面和照片原图不受这些参数影响。

首页点选设备或 NFC 唤起连接时，设备卡片向下展开显示连接状态。再次点击卡片任意位置即可取消连接并收起卡片。取景辅助、拍摄计划和相机参数在竖屏从底部滑入，横屏全屏取景时从右侧滑入。点「完成」或面板外侧收起。

## NFC 一碰启动
此版本显示名为光屿 NFC，应用 ID 与 Imaging Edge Mobile 相同（com.sony.playmemories.mobile），由本地测试密钥签名，非索尼官方版本。与官方应用不能同时安装或互相覆盖。可保留旧版光屿，两个应用的配对信息各自独立。

同时处理标准 NDEF 入口和手机 NFC 服务通过应用记录直接打开首页的情况。2.2 在 Android 13 及以上机型上对已授权、已配对并开启自动连接的相机提前发起 Wi-Fi 请求，与界面初始化并行。新相机和缺少权限时仍等待界面确认。Android 14 及以上支持时优先使用上次成功连接的信道，前台超过 4.2 秒仍未接入则补做一次全频段请求。已配对的 NFC 冷启动在 Wi-Fi 接入前收到系统失败回调时，最多间隔 1.5 秒、3 秒自动重试两次。共用 45 秒连接时限，点击设备卡片可取消。取景优先，拍摄参数分批加载。可用 adb logcat -s FocusLinkSpeed:I 查看从应用收到 NFC 到请求 Wi-Fi、网络可用、接口响应、首帧绘制和参数加载的累计毫秒数。若系统只提供启动信息，使用已保存的热点配置。普通点击桌面图标仍进入首页。首次使用请先在设置中保存热点或在识别到新标签时确认配对。安装后手动打开一次，启用手机 NFC 并解锁屏幕，将手机 NFC 感应区贴在相机 N 标记上。首次按提示确认保存相机热点和系统配对。如果标签不含可识别的 A7 II 凭据，需要先在光屿 NFC 中配置热点。强行停止应用后请手动启动一次。NFC 入口处理 application/x-sony-pmm，Android 17 使用受系统权限保护的专用入口。解析器参考 https://github.com/WWNNL/SonyCameraTransfer 的标签字段说明。

## 使用
1. 相机打开应用程序列表里的智能遥控，或打开无线菜单中的发送到智能手机。两种模式不能同时运行。
2. 在首页右上角的「设置 → 相机热点」中填写完整热点名及密码，保存后密码由 Android Keystore 加密。选中 α7 II 时，如开启自动连接，应用将请求该热点。在支持配套设备的 Android 13 及以上设备中，首次直连需打开 Wi-Fi 和系统定位并在配对弹窗确认相机。后续使用已配对热点的 BSSID 和 SSID 请求直连。若相机更换热点地址，请忘记热点后重新配对。忘记热点会删除应用内凭据并解除应用与该设备的配对，不删除系统保存的 Wi-Fi。
3. 若已在系统 Wi-Fi 连上相机，直接点首页设备卡片即可。应用将识别遥控或导入模式。切换相机模式后请断开并重新选择设备。
4. 遥控提供取景、网格、快门、相机支持的延时和曝光补偿。拍摄后保存相机返回的 JPEG，尺寸由相机决定。若提示传输失败，先检查相机是否已拍下再重试。
5. 相机相册右上角可选择 2、3、4 列。多选时可按日期选择本组已加载照片。向下滑动时自动加载下一批，每批最多 12 个项目，按相机日期分组。点击缩略图全屏查看，左右滑动切换，双击或双指缩放（1–6 倍），放大后单指平移。原始大小下单指下拉返回相册。点顶部下载。长按并拖动可连续选择，松手后可点按增减选择，再点批量下载。文件保存到 Pictures/FocusLink。优先 ORG 原图，否则取可用 JPEG。仅支持静态照片，未实现 RAW、视频和后台同步。请在传输时保持应用前台。

## 遥控拍摄
- 竖屏取景在顶部 α7 II 旁显示机身电量。相册不请求或显示机身电量。实测 ILCE-7M2 固件 4.00 的发送到智能手机模式未开放遥控接口，公开的 DLNA 服务也未提供电量。横竖屏均隐藏待机字样，忙碌时快门外圈显示旋转光环，完成后恢复白圈。横竖屏取景中断或手动暂停后，取景框中央会显示状态提示，轻点取景框即可恢复，需保持相机连接。点击取景画面对焦时，绿色对焦框高亮一次后淡出，不触发快门光环。高亮表示已点选该区域，不代表机身已合焦。横屏取景会隐藏系统栏。左侧黑边顶部显示机身电量和录像提示，底部显示拍摄方式及进度。每次进入横屏时默认收起刻度尺，点画面右侧参数，左侧显示竖向滑动刻度尺，固定橙色指示线对应当前档位，上下拖动后松手或直接点选档位即可应用，再点当前参数收起。竖屏点 EV 打开档位菜单，当前曝光补偿带有勾选标记。快门下方可切换构图线、直方图、峰值和斑马纹。相机回传前可继续调整横屏刻度和竖屏 EV。同一参数尚未发出的调整会合并，保留最后一次选择。快门会等前面的调节完成后执行。灰色参数在当前机身模式下只读。右侧从上到下为拍摄计划、快门和参数，左侧为退出、辅助和锁定。
- 取景左上角显示机身上报的电量，3/4 表示四格中的三格。未提供时显示横线。
- 取景框下方显示常用参数。带橙色箭头的数值可以点开调整，灰色为只读。右上角进入取景辅助和设备接口，取景框右下角进入横屏。快门两侧分别打开拍摄计划和完整参数。下拉菜单可滚动，点空白处或系统返回键收起。
- 「拍摄计划」选择单张、间隔（1–999 张，1–3600 秒）或 3 张包围曝光（±1、2、3 EV），可以额外设置 0–3600 秒启动倒计时。相机自身的自拍延时会叠加。应用保持前台，回传未结束时不会重叠拍摄。停止按钮取消后续照片，不会撤销已触发的快门。
- 包围曝光需要机身允许调整 EV。先确认相机能使用曝光补偿，切换机身拨盘后刷新参数，必要时重连。按暗、中、亮分别保存，不自动合成 HDR。结束后尝试恢复原值，断电或断线后请核对机身设置。
- 可切换横屏、控件锁定、三种构图线、双指取景放大和单指平移。直方图、绿色峰值与橙色高光条纹由手机根据实时取景估算，不写入照片。辅助设置提供高光和峰值阈值、音量键快门、单张回看。返回键可解锁或退出横屏。
- 设备接口中绿色为当前可用。参数和录像、变焦、触摸对焦等依相机实际开放的 API 启用。切换到其他模式不保证能使用所有功能。相机未提供电量或手动调焦步进时不会模拟这些数值。音量键快门仅在遥控页开启后有效。
- 遥控回传 JPEG 的大小由相机决定。本机实拍 1616×1080。下载存储卡原图请切换到发送到智能手机模式。

## 构建与测试
Windows PowerShell 7、JDK 24、Android SDK platforms/android-37.2 和 build-tools/37.0.0。设置 JAVA_HOME 与 ANDROID_SDK_ROOT 后执行 ./build.ps1。使用本地 .build/debug.p12 测试签名，发布请使用 -Keystore 和 -KeyAlias 并设置 APK_KEYSTORE_PASSWORD。源码包不含密钥，新签名无法覆盖已安装版。
界面交互测试依赖 Node.js 和 jsdom，可用 `npm install --no-save jsdom@24.1.3` 安装依赖，然后运行 node tests/appearance.cjs、node tests/dial-queue.cjs、node tests/dial.cjs、node tests/nfc.cjs、node tests/album.cjs、node tests/photos.cjs 和 node tests/remote.cjs。以下命令测试通信协议和 NFC 标签解析。
```
javac -d .build src/main/java/Ptp.java src/main/java/Live.java tests/ProtocolTest.java src/main/java/SonyTag.java tests/SonyTagTest.java src/main/java/HotspotRetry.java tests/HotspotRetryTest.java
java -cp .build cn.focuslink.camera.ProtocolTest
java -cp .build cn.focuslink.camera.SonyTagTest
java -cp .build cn.focuslink.camera.HotspotRetryTest
javac -d .build src/main/java/UsbPtp.java tests/UsbPtpTest.java
java -cp .build cn.focuslink.camera.UsbPtpTest
node tests/usb.cjs
```
已实测 Android 17 RMX6699 和 ILCE-7M2 的 8080 遥控服务、实时取景、延时切换、64321 DLNA 目录、缩略图及 6000×4000 JPEG 保存。PTP/IP 备用通道仅做模拟测试。已在 RMX6699 上实测从普通 Wi-Fi 自动切入相机热点，配对后再次点选无需进入 WLAN 设置。已实拍单张、3 张 ±1 EV 包围曝光并确认恢复 0 EV，以及 3 秒倒计时后 5 秒间隔的两张照片。本应用仅供测试，支持的能力取决于相机端应用版本。

参考 [智能遥控](https://helpguide.sony.net/ilc/1450/v1/en/contents/TP0000301905.html)、[发送到智能手机](https://helpguide.sony.net/ilc/1450/v1/en/contents/TP0000301907.html)、[本地网络权限](https://developer.android.com/privacy-and-security/local-network-permission)。Vue 许可证见 src/main/assets/vue-LICENSE.txt。

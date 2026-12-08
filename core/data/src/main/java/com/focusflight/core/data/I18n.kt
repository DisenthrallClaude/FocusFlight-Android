package com.focusflight.core.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

enum class AppLanguage(val code: String, val native: String) { System("system", "System / 跟随系统"), Zh("zh", "简体中文"), En("en", "English") }

/**
 * App-wide UI language (Settings → Language), persisted. English strings are the keys; [t] returns the
 * Simplified Chinese text when Chinese is active. Reading [I18n.zh] inside composition makes every
 * screen recompose on a switch, so the change applies instantly without restarting.
 */
object I18n {
    var language by mutableStateOf(AppLanguage.System); private set
    val zh: Boolean get() = when (language) {
        AppLanguage.Zh -> true; AppLanguage.En -> false
        AppLanguage.System -> Locale.getDefault().language == "zh"
    }

    fun init(context: Context) {
        val c = context.getSharedPreferences("ff_lang", Context.MODE_PRIVATE).getString("lang", "system")
        language = AppLanguage.entries.firstOrNull { it.code == c } ?: AppLanguage.System
    }

    fun set(context: Context, l: AppLanguage) {
        language = l
        context.getSharedPreferences("ff_lang", Context.MODE_PRIVATE).edit().putString("lang", l.code).apply()
    }

    internal val ZH: Map<String, String> = mapOf(
        // nav / greetings
        "Focus" to "专注", "Stats" to "统计", "Archive" to "档案",
        "Good morning!" to "早上好！", "Good afternoon!" to "下午好！", "Good evening!" to "晚上好！",
        // stats
        "Focus Time" to "专注时长", "Scenarios" to "场景", "Flights" to "航班", "No Data" to "暂无数据", "Today" to "今天",
        "Edit records" to "编辑记录", "Filter" to "筛选", "TIME RANGE" to "时间范围", "All" to "全部", "Day" to "日", "Week" to "周", "Month" to "月", "Year" to "年",
        "No flights yet." to "还没有航班。", "Tap a flight to change its scenario or status, or remove it." to "点按航班可修改场景、状态或删除。",
        "Details" to "详情", "Status" to "状态", "Date" to "日期", "Focus time" to "专注时长", "Distance" to "距离", "Seat" to "座位", "Seat " to "座位 ", "Scenario" to "场景",
        // archive
        "WORLD" to "世界", "Your Globe" to "你的地球", "Your Globe\nExplore in 3D" to "你的地球\n3D 探索", "World Card" to "世界卡", "Airports" to "机场",
        "View Details" to "查看详情", "Airport Visited" to "个机场已到访", "PREFERENCES" to "偏好设置", "Airplane Mode" to "飞行模式", "App Icon" to "应用图标",
        "Home Map Style" to "首页地图样式", "Settings" to "设置", "FLIGHT LOG" to "飞行日志", "Flight Log" to "飞行日志", "No tickets yet" to "还没有机票",
        "Your first flight will land here" to "你的第一个航班会降落在这里", "AROUND EARTH" to "环绕地球", "Around Earth" to "环绕地球", "Flown" to "已飞行",
        "Longest" to "最远", "MILESTONES" to "里程碑", "Your focus, measured in distance" to "用距离丈量你的专注", "Great Wall" to "长城", "Equator" to "赤道", "To the Moon" to "飞向月球",
        "Complete a focus flight to collect your first airport." to "完成一次专注飞行，收集你的第一个机场。", "This flight was removed." to "该航班已删除。",
        "SCENARIO" to "场景", "Drag to spin · it returns home by itself" to "拖动旋转 · 松手自动回到家",
        "COMPLETED" to "已完成", "CANCELED" to "已取消", "Completed" to "已完成", "Canceled" to "已取消",
        "Mark as completed" to "标记为已完成", "Mark as canceled" to "标记为已取消", "Delete flight" to "删除航班", "Tap again to delete" to "再点一次删除",
        // preferences
        "Not set" to "未设置", "On" to "开启", "Off" to "关闭", "Ask me each flight" to "每次起飞时询问", "Do Not Disturb during flights" to "飞行时开启勿扰",
        "Keep notifications on" to "保持通知", "Do Not Disturb access" to "勿扰权限", "Granted" to "已授权", "Not granted" to "未授权",
        "Silence notifications while you are in the air" to "飞行途中静音通知",
        "When on, FocusFlight switches the phone to priority-only Do Not Disturb at takeoff and restores it after landing. Android asks you to grant access once." to
            "开启后，起飞时手机切换为「仅优先」勿扰模式，降落后自动恢复。首次需要在系统中授权。",
        "Changes the icon on your home screen" to "更换桌面图标", "Your launcher may take a moment to refresh the icon." to "桌面可能需要片刻刷新图标。",
        "Default" to "默认", "Silver" to "银色", "Midnight" to "午夜", "Terra" to "大地", "Graphite" to "石墨", "Relief" to "地形",
        "How the globe looks on the Focus screen" to "专注页地球的外观", "Natural monochrome relief" to "自然单色地貌", "Darker, low-contrast night look" to "更暗、低对比的夜色",
        "Bright polished silver" to "明亮的抛光银", "Tags you pick before each flight" to "每次起飞前选择的标签", "New scenario…" to "新场景…", "Restore defaults" to "恢复默认",
        "Haptics" to "触感反馈", "Keep screen on in flight" to "飞行时屏幕常亮", "Reduce motion" to "减少动态效果", "Distance unit" to "距离单位", "Kilometers" to "公里", "Miles" to "英里",
        "Sounds" to "声音", "Cabin ambience in flight" to "机舱环境音", "Weather on Focus" to "首页显示天气", "Language" to "语言",
        "FLIGHT" to "飞行", "Takeoff city" to "起飞城市", "Random" to "随机", "Harbor" to "港湾", "Isles" to "群岛", "Delta" to "三角洲", "Bay" to "海湾",
        "Window view" to "舷窗景色", "Sea of clouds" to "云海", "Clouds & rainbow" to "云海与彩虹", "City below" to "下方城市", "In-flight map" to "机上地图",
        "DATA" to "数据", "Clear sample flights" to "清除示例航班", "Erase all flight history" to "清除全部飞行记录", "Tap again to erase everything" to "再点一次全部清除",
        "Sample flights removed" to "示例航班已清除", "All history erased" to "全部记录已清除", "ABOUT" to "关于", "3D renderer" to "3D 渲染", "GPU" to "GPU", "Version" to "版本",
        "Filament (GPU)" to "Filament（GPU）", "CPU fallback" to "CPU 兜底",
        // route planner
        "Start Focus Flight" to "开始专注飞行", "City, airport or IATA code" to "城市、机场或三字码", "Cancel" to "取消",
        "Anywhere" to "全部", "Domestic" to "国内", "International" to "国际",
        // boarding / cabin
        "FOCUS FLIGHT PASS" to "专注登机牌", "Boarding" to "登机", "Boarding Now" to "正在登机", "Check in" to "值机", "Swipe along the line to tear" to "沿虚线滑动撕下票根",
        "Select Cabin" to "选择舱位", "Economy" to "经济舱", "Premium Economy" to "超级经济舱", "Business" to "商务舱", "First" to "头等舱", "Lie-flat" to "可平躺",
        "Continue" to "继续", "What are you focusing on?" to "你要专注做什么？", "Your scenario is stamped on the ticket and counted in Stats." to "场景会印在机票上，并计入统计。",
        "Custom…" to "自定义…", "Board" to "登机",
        "Airplane mode for this flight?" to "本次飞行开启飞行模式？", "Do Not Disturb silences notifications until you land." to "勿扰模式会静音通知，直到降落。",
        "Turn on Do Not Disturb" to "开启勿扰", "Not this time" to "这次不用", "Remember my choice" to "记住我的选择",
        // in flight
        "FocusFlight" to "FocusFlight", "Time Remaining" to "剩余时间", "Distance Remaining" to "剩余距离", "Holding pattern" to "盘旋等待",
        "Resume Flight" to "继续飞行", "End Flight" to "结束航班", "Tap again to end the flight" to "再点一次结束航班",
        "WELCOME TO" to "欢迎来到", "FLIGHT ENDED EARLY" to "航班提前结束", "View Ticket" to "查看机票", "Done" to "完成",
        "Following the aircraft" to "跟随飞机", "North up" to "北向朝上", "Map" to "地图", "Airplane mode · Do Not Disturb on" to "飞行模式 · 勿扰已开启",
        "Do Not Disturb off" to "勿扰已关闭", "Allow Do Not Disturb access for FocusFlight" to "请允许 FocusFlight 使用勿扰权限",
        "Window" to "舷窗", "Close window" to "关闭舷窗", "CLOUDS" to "云海", "RAINBOW" to "彩虹", "CITY" to "城市",
        // weather
        "Clear" to "晴", "Partly cloudy" to "多云", "Overcast" to "阴", "Fog" to "雾", "Drizzle" to "毛毛雨", "Rain" to "雨", "Snow" to "雪", "Showers" to "阵雨", "Thunderstorm" to "雷暴",
        "min" to "分钟", "sec" to "秒", "h" to "小时",
        "App icon" to "应用图标",
        // round 3
        "1 flight a day" to "每天 1 次",
        "Already have an account? Sign in" to "已有账号？登录",
        "BY AIR MAIL · PAR AVION" to "航空信 · BY AIR MAIL",
        "Check for updates" to "检查更新",
        "Check for updates automatically" to "自动检查更新",
        "Checking…" to "正在检查…",
        "City lights on the night side" to "夜半球的城市灯光",
        "Cleared for departure" to "准许起飞",
        "Codes look like FF-XXXX-XXXX. Each one opens membership for a set number of days." to "激活码形如 FF-XXXX-XXXX，每个码开通固定天数的会员。",
        // round 4
        "Lishu" to "隶书", "White noise in flight" to "飞行白噪音", "Cabin" to "机舱", "Rain" to "雨声", "Wind" to "风声",
        "GRAPHICS" to "画质", "Graphics quality" to "画质档位", "Auto" to "自动", "High" to "高", "Medium" to "中", "Low" to "低",
        "Device check" to "设备检测结果", "This device" to "本机", "score" to "评分", "Memory" to "内存", "supported" to "可用", "not supported" to "不可用",
        "Frame test" to "帧率测试", "Supported" to "支持", "Simplified" to "已简化", "Static" to "静态版",
        "Launch moon" to "开屏月球", "Liquid glass" to "液态玻璃", "Globe" to "首页地球", "Cabin window clouds" to "舷窗云海", "Map camera" to "地图相机刷新",
        "Cloud shadows" to "云影", "Contrails & nav lights" to "尾迹与航灯", "3D aircraft & city" to "3D 飞机与城市",
        "Follow" to "跟随", "North" to "北向", "Route" to "总览", "View" to "视角", "Map style" to "地图样式", "Aircraft" to "飞机", "Window" to "舷窗",
        "PRIVATE MEMBERSHIP · BY INVITATION" to "私享会员 · 受邀开启", "Passenger" to "尊贵旅客", "Tap to open" to "轻点开启", "Tap the card for details · tap outside to close" to "轻触会员卡查看详情 · 点空白处收起",
        "unlimited flights" to "不限次数",
        "Heading up" to "机头朝上", "Tap a style" to "点选地图样式", "Pause" to "暂停", "Resume" to "继续", "Airplane mode" to "飞行模式", "Full screen" to "全屏",
        "Come back tomorrow" to "明天再来",
        "Create account" to "注册账号",
        "Download failed" to "下载失败",
        "Download update" to "下载更新",
        "Drag on the glass to pull the shade" to "在玻璃上拖动可拉下遮光板",
        "Early access to new routes and features" to "新航线与新功能抢先体验",
        "Enter FocusFlight" to "进入 FocusFlight",
        "Enter invite code" to "输入激活码",
        "Every cabin, every takeoff city and window view" to "所有舱位、起飞城市与舷窗窗景",
        "Every focus is a flight" to "每一次专注，都是一次飞行",
        "Everything in FocusFlight works without an account. Members will fly without the daily limit." to "FocusFlight 的全部功能无需账号即可使用。会员将不受每日次数限制。",
        "FREE" to "免费",
        "Flight log sync across devices with your account" to "飞行日志随账号多设备同步",
        "Fly until you land — focused." to "专注飞行，直到降落。",
        "Font" to "字体",
        "Free" to "免费",
        "Free plan" to "免费版",
        "Free plan · 1 flight a day" to "免费版 · 每天 1 次",
        "Full statistics history and yearly report" to "完整统计历史与年度报告",
        "GUEST PASSENGER" to "访客乘客",
        "Guest" to "旅客",
        "Install" to "安装",
        "Invite code" to "激活码",
        "Just a username and a password." to "只需用户名和密码。",
        "MEMBER" to "会员",
        "MEMBER BENEFITS" to "会员权益",
        "MEMBERSHIP PLAN COMING SOON" to "会员计划即将开放",
        "Member" to "会员",
        "Member card" to "会员卡",
        "Member · unlimited flights" to "会员 · 不限次数",
        "Membership" to "会员",
        "Membership is opened only with an invite code. FocusFlight has no in-app payments." to "会员仅可通过激活码开通，App 内没有支付。",
        "Membership opened" to "会员已开通",
        "Membership plan coming soon" to "会员计划即将开放",
        "New here? Create an account" to "第一次来？注册账号",
        "OK" to "好的",
        "PLAN & UPDATES" to "方案与更新",
        "Password" to "密码",
        "Password needs at least 8 characters" to "密码至少 8 位",
        "Pick a destination within reach." to "选一个够得着的目的地。",
        "Please sign in again" to "请重新登录",
        "Please wait…" to "请稍候…",
        "Redeem" to "兑换",
        "Request failed" to "请求失败",
        "Retry" to "重试",
        "Service offline — your flights still count on this phone." to "服务暂不可用，本机仍会正常计数。",
        "Sign in" to "登录",
        "Sign in first to redeem an invite code" to "请先登录再兑换激活码",
        "Sign out" to "退出登录",
        "Signed in" to "已登录",
        "Signed out" to "已退出",
        "Something went wrong. Please try again." to "出了点问题，请稍后再试。",
        "Swipe up to lift the moon" to "上滑，托起月亮",
        "TODAY" to "今日",
        "TODAY'S FLIGHT IS COMPLETE" to "今日航班已完成",
        "Tap to break the seal" to "轻点拆开火漆",
        "Tear your boarding pass." to "撕下你的登机牌。",
        "That invite code doesn't exist" to "激活码不存在",
        "That invite code has expired" to "激活码已过期",
        "That invite code has no uses left" to "激活码已被用完",
        "That username is taken" to "用户名已被占用",
        "The FocusFlight service can't be reached right now. Your flights still count on this phone — try again later." to "暂时连不上 FocusFlight 服务。本机仍会正常计数，请稍后再试。",
        "The FocusFlight service is having trouble. Try again later." to "FocusFlight 服务暂时故障，请稍后再试。",
        "The free plan flies once a day. Your next flight opens at midnight." to "免费版每天可飞 1 次，下一次航班在今晚 0 点开放。",
        "To the passenger in seat" to "致座位上的乘客",
        "Too many attempts — wait a minute" to "尝试太频繁，请稍等一分钟",
        "True-colour Blue Marble with clouds" to "真彩蓝色弹珠与云层",
        "Unlimited flights" to "不限次数",
        "Unlimited focus flights every day" to "每天不限次数的专注飞行",
        "Update available" to "有新版本",
        "Update server unreachable" to "更新服务器无法访问",
        "Use 3–24 letters, digits or _" to "使用 3–24 位字母、数字或下划线",
        "Username" to "用户名",
        "VALID THRU" to "有效期至",
        "Volume" to "音量",
        "Welcome aboard" to "欢迎登机",
        "When on, FocusFlight switches the phone to priority-only Do Not Disturb at takeoff and restores it after landing. Android asks you to grant access once." to "开启后，起飞时手机会切换到「仅限优先」勿扰模式，降落后恢复。首次需要在系统中授权一次。",
        "Wrong username or password" to "用户名或密码错误",
        "You're up to date" to "已是最新版本",
        "You've already redeemed this code" to "你已兑换过这个激活码",
        "Your free flight comes back every day at midnight (local time)." to "免费次数每天本地时间 0 点恢复。",
        "days" to "天",
        "next flight tomorrow" to "下一班明天起飞",
        "s" to "秒",
        "today's flight is ready" to "今日航班已就绪",
        "Aviator" to "航空",
        "Modern" to "现代",
        "Classic" to "经典",
        "Source Han" to "思源黑体",
        "System" to "系统字体",
        "Satellite" to "卫星",
        "Streets" to "城市街道",
        "City lights" to "城市灯光",
    )
}

/** Localised UI text: English key → current language. */
fun tx(s: String): String = if (I18n.zh) I18n.ZH[s] ?: s else s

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
    )
}

/** Localised UI text: English key → current language. */
fun tx(s: String): String = if (I18n.zh) I18n.ZH[s] ?: s else s

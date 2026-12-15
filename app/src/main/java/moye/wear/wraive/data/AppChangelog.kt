package moye.wear.wraive.data

internal data class AppReleaseNotes(
    val version: String,
    val notes: List<String>
)

/** Newest first; the About screen shows the entry matching BuildConfig.VERSION_NAME. */
internal val appReleaseNotes = listOf(
    AppReleaseNotes(
        version = "1.3.0",
        notes = listOf(
            "新增会话时间轴浮窗，长按滚动条可快速跳转并支持分页加载更早对话",
            "重做翻译工作台，提供语言与助手选择、可保存的语言预设和可编辑译文",
            "修复全局搜索结果无法跳转到目标消息的问题",
            "折叠历史会话改为每次手势上滑追加显示 5 条",
            "修复手机高密度屏幕下部分公式显示异常的问题",
            "同一会话内可切换思考与非思考模式，取代独立快速问答入口",
            "会话底部新增思考开关与输入双按钮，回到底部时弹出并回弹",
            "修复翻译工作台自定义目标语言左滑删除难触发的问题",
            "新增思考过程滚动预览与耗时，完整显示仓库更新说明"
        )
    ),
    AppReleaseNotes(
        version = "1.2.0",
        notes = listOf(
            "菜单跟进了原项目的分类排序和快捷工具",
            "新增了菜单内的快速问答模式，此模式关闭模型思考",
            "新增了首页的全局搜索快捷入口",
            "新增了大部分按钮的触觉反馈",
            "新增“输入页按钮极简化”的开关，设置~外观与行为~对话行为-\"输入页按钮极简化\"",
            "修复了进入消息操作后返回会定位到底部的问题",
            "修复了下角标为字母时被错误显示的问题",
            "修复了复杂公式无法正常显示的问题",
            "修复了正在输出回复时，定位到底部的按钮位置被异常抬高的问题",
            "修复了软件内下载完更新后，如果没有被授权安装未知应用，打开之后返回应用需要重新下载一次的问题",
            "修复了会话中还没滚动到输入按钮消失，定位到底部的按钮就出现了的问题",
            "修复了正在输出回复时，停止回答按钮会抽搐的问题",
            "修复了部分返回、取消、保存按钮点击后没有返回动画的问题",
            "优化了会话消息过多时的卡顿问题"
        )
    ),
    AppReleaseNotes(
        version = "1.1.1",
        notes = listOf(
            "数学公式会针对设备ppi自适应调整大小"
        )
    ),
    AppReleaseNotes(
        version = "1.1.0",
        notes = listOf(
            "定位底部按钮移到底部，长按可以直接打开输入窗口",
            "历史对话会自动按照时间折叠",
            "新增余额查询",
            "新增思考强度切换",
            "新增打开输入窗口不自动打开输入法的开关",
            "新增显示比例调整",
            "对话内查看图片支持双指缩放",
            "新增深浅色主题切换",
            "新增更新检查，支持Gitee/GitHub源"
        )
    ),
    AppReleaseNotes(
        version = "1.0.0",
        notes = listOf(
            "输入消息时若返回，会自动保存草稿",
            "输入消息页面新增选项“拍照”、“上传图片”",
            "上传的附件支持一键清除",
            "语音输入新增支持DeepSeek ASR服务，填入API Key即可使用",
            "语音输入不支持系统识别的设备现不会直接闪退，改为报错提示",
            "AI回复长表格不再因屏幕尺寸而被压缩，表格现已支持左右滑动",
            "导入模型供应商配置删除了原项目的“相机扫码”、“从图片读取”功能。改为导出和导入加密的配置文本",
            "设置~外观与行为~添加了“屏蔽右滑返回”功能",
            "软件强调色改为#EEF3FF"
        )
    )
)

internal fun releaseNotesFor(version: String): AppReleaseNotes =
    appReleaseNotes.firstOrNull { it.version == version } ?: appReleaseNotes.first()

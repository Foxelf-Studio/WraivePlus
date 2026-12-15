package moye.wear.wraive.data

internal data class AppReleaseNotes(
    val version: String,
    val theme: String? = null,
    val notes: List<String>
)

/** Newest first; the About screen shows the entry matching BuildConfig.VERSION_NAME. */
internal val appReleaseNotes = listOf(
    AppReleaseNotes(
        version = "1.3.1",
        notes = listOf("我忘记改应用内的更新日志了，这版补上了😂")
    ),
    AppReleaseNotes(
        version = "1.3.0",
        theme = "优化使用体验，高效学习",
        notes = listOf(
            "新增会话时间轴，长按滚动条打开，可以快速定位以往对话",
            "新增公式查看功能，点击公式即可进入，支持无界放大、拖动",
            "新增思考过程流式展示（此版本不够优雅，后续会优化）",
            "重做翻译工作台，译文可编辑，支持快速切换目标语言、添加预设语言，左滑删除预设",
            "翻译工作台新增特色档位\"文言文→白话文\"，文言字词快速翻译，支持多义输出",
            "会话内输入消息按键改为双按钮，可快速切换思考与非思考模式",
            "快速问答模式和普通模式已合并",
            "主页UI优化，菜单移到上方",
            "进一步优化进入长会话的流畅度，大幅降低卡顿",
            "部分界面底部的返回按钮替换成回到顶部",
            "修复全局搜索无法定位到原消息位置的问题",
            "修复应用内更新无法完整显示更新日志的问题",
            "修复手机高密度屏幕下部分公式显示异常的问题"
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

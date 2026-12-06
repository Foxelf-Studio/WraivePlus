package moye.wear.wraive.data

internal data class AppReleaseNotes(
    val version: String,
    val notes: List<String>
)

/** Newest first; the About screen shows the entry matching BuildConfig.VERSION_NAME. */
internal val appReleaseNotes = listOf(
    AppReleaseNotes(
        version = "1.2.0",
        notes = listOf(
            "修复消息操作返回后聊天自动回到底部",
            "余额菜单每次打开自动刷新",
            "修复全屏界面底部返回动画与供应商选择返回栈",
            "大量消息会话改为分页加载，进入更快",
            "降低低内存与低版本设备的图片解码和缓存开销",
            "减少聊天滚动与 Markdown 渲染的重复计算",
            "修复 \\dfrac 等公式与字母下标显示异常",
            "会话首屏改为加载最近 15 条消息",
            "菜单新增快捷工具与管理分类，并增加快速问答模式",
            "首页新对话右侧新增全局搜索",
            "新增按钮触觉反馈开关与输入页按钮极简化",
            "修复安装未知应用授权后重复下载更新包",
            "修复滑动误触振动与首页搜索按钮图标偏移",
            "表格内数学公式使用完整排版，保留分数、范数与上下标",
            "修复复杂公式源码被改写及异步绘制时的高度裁切",
            "兼容绝对值公式命令，修复列表缩进及中文句尾长公式溢出",
            "修复含中文标签的公式被压平，完整保留投影公式的分数、向量和 cos θ",
            "修复普通文字公式回退中命令前缀误替换与分数内容丢失",
            "极简输入按钮改用专用图标按钮，修复图标在容器内未居中",
            "回到底部按钮等待输入或停止按钮完全收起后出现，修复提前显示及切换重叠",
            "快速问答明确关闭 DeepSeek 思考，修复非思考联网搜索与客户端工具混用导致请求被拒",
            "修复 DeepSeek Responses 与 Anthropic 协议未明确关闭思考，以及自定义参数覆盖快速问答设置",
            "修复模型和供应商配置保存取消跳过退出动画，退出期间保留编辑内容",
            "统一修复设置编辑器、更新、文件相册选择和聊天输入的关闭生命周期，后续跳转等待退出完成"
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

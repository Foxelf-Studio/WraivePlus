package moye.wear.wraive.data

import org.junit.Assert.assertEquals
import org.junit.Test

class AppChangelogTest {
    @Test
    fun release132MatchesApprovedChangelog() {
        val release = appReleaseNotes.first()
        assertEquals("1.3.2", release.version)
        assertEquals("优化基础功能体验，修复上版带来的大片bug", release.theme)
        assertEquals(listOf(
            "修复了模型输出时极其卡顿的问题",
            "修复输入框占位符位置异常的问题",
            "修复会话时间轴打开时不会定位到最新消息的问题",
            "修复了模型输出完毕后，会被强制定位到消息开头附近的问题",
            "修复了消息末端文字被截断的问题",
            "修复了切换供应商查询余额时不会立刻切换查询的问题",
            "优化了流式思考展示的流畅度和动画效果",
            "会话时间轴改成进入新界面",
            "DeepSeek 官方接口启用原生标题生成，其他供应商沿用本地生成",
            "为更改模型的上下文长度和输出长度上限添加了预设档位，可针对模型进行快速设置",
            "汉化了模型能力选择界面",
            "展开的思考过程将放在一个限高的多行文本框内",
            "余额查询接入CC Switch的通用模板",
            "极简按钮“语音输入”录制状态改成显示\"■ 12s\"",
            "停止回答按钮改为悬浮按钮"
        ), release.notes)
    }

    @Test
    fun release130ListsAllRequestedFeaturesAndFixes() {
        val notes130 = releaseNotesFor("1.3.0")
        assertEquals("优化使用体验，高效学习", notes130.theme)
        assertEquals(
            listOf(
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
            ),
            notes130.notes
        )
        assertEquals("1.3.0", releaseNotesFor("1.3.0").version)
    }

    @Test
    fun release131ExplainsThatItsOnlyChangeIsTheCorrectedInAppChangelog() {
        val notes131 = releaseNotesFor("1.3.1")
        assertEquals("1.3.1", notes131.version)
        assertEquals(listOf("我忘记改应用内的更新日志了，这版补上了😂"), notes131.notes)
        assertEquals(listOf("1.3.2", "1.3.1", "1.3.0", "1.2.0", "1.1.1", "1.1.0", "1.0.0"),
            appReleaseNotes.map { it.version })
    }

    @Test
    fun release120MatchesTheApprovedFourteenLinesExactly() {
        assertEquals(listOf(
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
        ), releaseNotesFor("1.2.0").notes)
        assertEquals("1.2.0", releaseNotesFor("1.2.0").version)
        assertEquals("数学公式会针对设备ppi自适应调整大小", releaseNotesFor("1.1.1").notes.single())
    }
}

package moye.wear.wraive.data

import org.junit.Assert.assertEquals
import org.junit.Test

class AppChangelogTest {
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
        assertEquals("1.2.0", appReleaseNotes.first().version)
        assertEquals("数学公式会针对设备ppi自适应调整大小", releaseNotesFor("1.1.1").notes.single())
    }
}

package moye.wear.wraive.ui

import moye.wear.wraive.data.appReleaseNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class EnglishUiTest {
    @Test fun menusAndBuiltInHistoryHaveEnglishLabels() {
        val labels = listOf("未填写 API Key", "安装包签名校验失败", "选择供应商", "余额查询失败", "快捷工具", "输入页按钮极简化", "思考强度",
            "编辑上一条", "跟随助手", "上下文 Token", "自定义 Token 数", "查看更新历史", "更新历史", "当前版本 v1.2.0 · GitHub / Gitee",
            "正在从 Gitee 下载 · 72%", "GitHub 暂无 v1.0", "v1.3.2 · 暂无安装包")
        val notes = appReleaseNotes.flatMap { it.notes + listOfNotNull(it.theme) }
        (labels + notes).forEach { text ->
            assertFalse(text, english(text).any { it in '一'..'龥' })
        }
        assertEquals("Fetched 5 models", english("已获取 5 个模型"))
    }
}

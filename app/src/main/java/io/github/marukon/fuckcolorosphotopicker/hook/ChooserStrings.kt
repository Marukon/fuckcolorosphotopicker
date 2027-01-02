package io.github.marukon.fuckcolorosphotopicker.hook

import java.util.Locale

object ChooserStrings {
    private const val PHOTO_CHOOSER_EN = "Choose photo source"
    private const val PHOTO_CHOOSER_ZH_CN = "选择照片来源"

    private const val FILE_CHOOSER_EN = "Choose file source"
    private const val FILE_CHOOSER_ZH_CN = "选择文件来源"

    fun isSimplifiedChinese(locale: Locale = Locale.getDefault()): Boolean {
        if (!locale.language.equals("zh", ignoreCase = true)) return false
        val country = locale.country
        val script = locale.script
        return country.equals("CN", ignoreCase = true) ||
            script.equals("Hans", ignoreCase = true) ||
            (country.isEmpty() && script.isEmpty())
    }

    fun photoChooserTitle(locale: Locale = Locale.getDefault()): String {
        return if (isSimplifiedChinese(locale)) PHOTO_CHOOSER_ZH_CN else PHOTO_CHOOSER_EN
    }

    fun fileChooserTitle(locale: Locale = Locale.getDefault()): String {
        return if (isSimplifiedChinese(locale)) FILE_CHOOSER_ZH_CN else FILE_CHOOSER_EN
    }
}

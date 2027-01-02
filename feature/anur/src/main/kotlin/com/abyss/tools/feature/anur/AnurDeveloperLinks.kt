package com.abyss.tools.feature.anur

/**
 * 模块生态的开发者入口（「模块仓库」页签底部入口用）。只放 GitHub 上公开的文档与表单地址，
 * 不含任何数据通道 URL（索引 / 包地址仍只认 [com.abyss.tools.core.anur.AnurRegistryPolicy]）。
 */
object AnurDeveloperLinks {
    const val TUTORIAL = "https://github.com/abyss-tool/Abyss-Modules/blob/main/docs/WRITE_A_MODULE.md"
    const val HOST_API = "https://github.com/abyss-tool/Abyss-Modules/blob/main/docs/HOST_API.md"
    const val SUBMIT = "https://github.com/abyss-tool/Abyss-Modules/issues/new?template=module-submit.yml"
    const val TEMPLATE = "https://github.com/abyss-tool/anur-module-template"

    /** 页签入口按这个顺序展示。 */
    val entries: List<Pair<String, String>> = listOf(
        "写一个模块" to TUTORIAL,
        "投稿我的模块" to SUBMIT,
    )
}

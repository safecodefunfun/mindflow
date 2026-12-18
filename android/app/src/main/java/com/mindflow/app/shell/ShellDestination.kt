package com.mindflow.app.shell

/** 底部导航一级入口，与 PC 端 `Ribbon` 的 `RailSection` 对齐，顺序为 Ray / 知识库 / 笔记。 */
enum class ShellDestination(val label: String) {
    Ray("Ray"),
    KnowledgeBase("知识库"),
    Notes("笔记"),
}

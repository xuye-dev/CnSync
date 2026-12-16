package cn.mycac.cnsync.model

import kotlinx.serialization.json.Json

/** 全工程共用的 JSON 配置：空的可选字段不输出，读取时忽略未知字段以兼容服务器新增字段。 */
val AppJson: Json = Json {
    explicitNulls = false
    ignoreUnknownKeys = true
    encodeDefaults = true
}

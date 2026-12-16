package cn.mycac.cnsync.ui.detail

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.mycac.cnsync.BuildConfig
import cn.mycac.cnsync.domain.Diagnostics
import cn.mycac.cnsync.domain.LeagueProgress
import cn.mycac.cnsync.domain.RecordPresenter
import cn.mycac.cnsync.domain.WarScore
import cn.mycac.cnsync.model.ClanWarSnapshot
import cn.mycac.cnsync.model.ExtractRecord
import cn.mycac.cnsync.model.LeagueSnapshot
import cn.mycac.cnsync.model.MemberSnapshot
import cn.mycac.cnsync.model.RecordStatus
import cn.mycac.cnsync.model.RoundState
import cn.mycac.cnsync.model.ViewedRound
import cn.mycac.cnsync.model.WarClan
import cn.mycac.cnsync.ui.common.ScreenColumn
import cn.mycac.cnsync.ui.components.ButtonKind
import cn.mycac.cnsync.ui.components.ButtonRow
import cn.mycac.cnsync.ui.components.CnButton
import cn.mycac.cnsync.ui.components.ConfirmDialog
import cn.mycac.cnsync.ui.components.DataTable
import cn.mycac.cnsync.ui.components.HeroCard
import cn.mycac.cnsync.ui.components.KeyValueClan
import cn.mycac.cnsync.ui.components.KeyValueList
import cn.mycac.cnsync.ui.components.KeyValueRow
import cn.mycac.cnsync.ui.components.ListDivider
import cn.mycac.cnsync.ui.components.MoreRow
import cn.mycac.cnsync.ui.components.ScoreCard
import cn.mycac.cnsync.ui.components.SectionHeader
import cn.mycac.cnsync.ui.components.TableCell
import cn.mycac.cnsync.ui.components.TableColumn
import cn.mycac.cnsync.ui.components.Tip
import cn.mycac.cnsync.ui.components.TopTitle
import cn.mycac.cnsync.ui.theme.Palette
import cn.mycac.cnsync.ui.theme.Type

/** 折叠时显示的表格行数。 */
private const val PREVIEW_ROWS = 6

/** 06 记录详情：按记录状态显示上传结果、排查信息或重传操作。 */
@Composable
fun DetailScreen(viewModel: DetailViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }
    val record = state.record

    Box(Modifier.fillMaxSize()) {
        ScreenColumn {
            TopTitle("记录", "详情", onBack = onBack)
            when {
                record == null -> if (state.loaded) Tip("这条记录已被删除或超过保留条数。")
                record.status == RecordStatus.UPLOADED -> Uploaded(record, state.progress)
                record.status == RecordStatus.PENDING_RETRY -> Pending(record, state.retrying, onDelete = { confirmDelete = true }, onRetry = viewModel::retry)
                else -> Failed(record, onDelete = { confirmDelete = true })
            }
        }
        if (confirmDelete) {
            ConfirmDialog(
                title = "删除此记录？",
                body = "只删除本机记录；待重传的提取结果会一并删除，无法再重新上传。",
                confirm = "删除",
                onConfirm = {
                    confirmDelete = false
                    viewModel.delete(onBack)
                },
                onDismiss = { confirmDelete = false },
            )
        }
    }
}

/** 已上传：成员名单、部落战或联赛。 */
@Composable
private fun Uploaded(record: ExtractRecord, progress: LeagueProgress?) {
    val time = RecordPresenter.dayTime(record.createdAtMillis)
    val note = RecordPresenter.receipt(record)
    val members = record.members
    val war = record.war
    val league = record.league
    if (war != null) {
        HeroCard("UPLOADED · 批次 #${record.batchId}", "部落战数据已上传", "$time · $note")
        WarSummary(record, war)
        WarAttacks(war)
        WarLineup(war.clan, "本方")
        WarLineup(war.opponent, "对手")
    } else if (members != null) {
        HeroCard("UPLOADED · 批次 #${record.batchId}", "成员名单已上传", "$time · $note")
        MembersSummary(record, members)
        MembersTable(members)
    } else if (league != null) {
        HeroCard("UPLOADED · 批次 #${record.batchId}", "联赛数据已上传", "$time · $note")
        LeagueSummary(league, progress)
        league.viewed?.let { RoundDetail(it, league.teamSize) }
    }
}

/** 成员名单的概要。 */
@Composable
private fun MembersSummary(record: ExtractRecord, snapshot: MemberSnapshot) {
    KeyValueList {
        KeyValueClan("部落", snapshot.clanName, snapshot.clanTag)
        ListDivider()
        KeyValueRow("部落等级", snapshot.clanLevel.toString())
        ListDivider()
        KeyValueRow("联赛段位", snapshot.league?.label ?: "未记录")
        ListDivider()
        KeyValueRow("徽章编码", snapshot.badgeCode.toString())
        ListDivider()
        MemberCountRow(snapshot)
        record.stats?.let {
            ListDivider()
            KeyValueRow("提取用时", "${Diagnostics.seconds(it.elapsedMillis)} 秒")
        }
        ListDivider()
        KeyValueRow("游戏版本", record.gameVersion?.let { "国服 $it" } ?: "未知")
    }
}

/** 成员人数行：人数与游戏显示是否一致。 */
@Composable
private fun MemberCountRow(snapshot: MemberSnapshot) {
    val same = snapshot.members.size == snapshot.displayedCount
    KeyValueRow("成员人数") {
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = if (same) Palette.Win else Palette.Lose, fontWeight = FontWeight.Bold)) { append(snapshot.members.size.toString()) }
                append(if (same) " · 与游戏显示一致" else " · 游戏显示 ${snapshot.displayedCount}")
            },
            style = Type.Body.copy(fontSize = 13.sp),
        )
    }
}

/** 成员表：按职位与大本营排序，默认折叠。 */
@Composable
private fun MembersTable(snapshot: MemberSnapshot) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val sorted = snapshot.members.sortedWith(compareBy({ it.role.rank }, { -it.townHallLevel }))
    val shown = if (expanded) sorted else sorted.take(PREVIEW_ROWS)
    SectionHeader("成员", trailing = "按职位")
    Column {
        DataTable(
            listOf(TableColumn("名字", 3f), TableColumn("职位", 1.4f), TableColumn("大本营", 1.2f, alignEnd = true)),
            shown.map { member ->
                listOf(
                    { TableCell(member.name.ifBlank { "（空白名）" }, member.tag, color = if (member.name.isBlank()) Palette.Muted else Palette.Ink) },
                    { TableCell(member.role.label) },
                    { TableCell(member.townHallLevel.toString(), alignEnd = true) },
                )
            },
        )
        if (sorted.size > PREVIEW_ROWS) {
            MoreRow(if (expanded) "收起 ⌃" else "展开全部 ${sorted.size} 人 ⌄") { expanded = !expanded }
        }
    }
}

/** 部落战概要：双方部落、状态、时间与比分。 */
@Composable
private fun WarSummary(record: ExtractRecord, war: ClanWarSnapshot) {
    val (own, opponent) = WarScore.of(war)
    KeyValueList {
        KeyValueClan("本方", war.clan.name, war.clan.tag)
        ListDivider()
        KeyValueRow("本方等级 · 徽章编码", "${war.clan.level} 级 · ${war.clan.badgeCode}")
        ListDivider()
        KeyValueClan("对手", war.opponent.name, war.opponent.tag)
        ListDivider()
        KeyValueRow("对手等级 · 徽章编码", "${war.opponent.level} 级 · ${war.opponent.badgeCode}")
        ListDivider()
        KeyValueRow("状态", "${war.state.label} · ${war.teamSize} 对 ${war.teamSize}")
        ListDivider()
        KeyValueRow("开战", RecordPresenter.dayTime(war.startAtEpochSeconds * 1000))
        ListDivider()
        KeyValueRow("结束", RecordPresenter.dayTime(war.endAtEpochSeconds * 1000))
        record.stats?.let {
            ListDivider()
            KeyValueRow("提取用时", "${Diagnostics.seconds(it.elapsedMillis)} 秒")
        }
    }
    val total = war.teamSize * 2
    ScoreCard(
        own.stars,
        "${war.clan.name} · ${own.destructionPercentage}% · 进攻 ${own.attacks}/$total",
        opponent.stars,
        "${war.opponent.name} · ${opponent.destructionPercentage}% · 进攻 ${opponent.attacks}/$total",
    )
}

/** 部落战每刀，按进攻先后排列，默认折叠。 */
@Composable
private fun WarAttacks(war: ClanWarSnapshot) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    SectionHeader("进攻", trailing = "${war.attacks.size} 刀")
    if (war.attacks.isEmpty()) {
        Tip(if (war.state == RoundState.PREPARATION) "准备日还没有进攻。" else "还没有进攻记录。")
        return
    }
    val names = (war.clan.lineup + war.opponent.lineup).associateBy { it.tag }
    val sorted = war.attacks.sortedBy { it.order }
    val shown = if (expanded) sorted else sorted.take(PREVIEW_ROWS)
    Column {
        DataTable(
            listOf(
                TableColumn("进攻方 → 防守方", 3f),
                TableColumn("星数", 1f, alignEnd = true),
                TableColumn("摧毁率", 1.2f, alignEnd = true),
                TableColumn("用时", 1f, alignEnd = true),
            ),
            shown.map { attack ->
                val attacker = names[attack.attackerTag]
                val defender = names[attack.defenderTag]
                listOf(
                    {
                        TableCell(
                            "#${attack.order} " + (attacker?.let { "${it.mapPosition}. ${it.name}" } ?: attack.attackerTag),
                            "→ ${defender?.let { "${it.mapPosition}. ${it.name} · ${it.townHallLevel} 本" } ?: attack.defenderTag}",
                        )
                    },
                    { TableCell("${attack.stars}⭐", alignEnd = true) },
                    { TableCell("${attack.destructionPercentage}%", alignEnd = true) },
                    { TableCell(RecordPresenter.duration(attack.durationSeconds), alignEnd = true) },
                )
            },
        )
        if (sorted.size > PREVIEW_ROWS) {
            MoreRow(if (expanded) "收起 ⌃" else "展开全部 ${sorted.size} 刀 ⌄") { expanded = !expanded }
        }
    }
}

/** 部落战一方的名单，按地图位置排列，默认折叠。 */
@Composable
private fun WarLineup(clan: WarClan, side: String) {
    var expanded by rememberSaveable(clan.tag) { mutableStateOf(false) }
    val shown = if (expanded) clan.lineup else clan.lineup.take(PREVIEW_ROWS)
    SectionHeader("$side · ${clan.name}", trailing = "${clan.lineup.size} 人")
    Column {
        DataTable(
            listOf(TableColumn("位置", 1f), TableColumn("名字", 3f), TableColumn("大本营", 1.2f, alignEnd = true)),
            shown.map { member ->
                listOf(
                    { TableCell(member.mapPosition.toString()) },
                    { TableCell(member.name.ifBlank { "（空白名）" }, member.tag, color = if (member.name.isBlank()) Palette.Muted else Palette.Ink) },
                    { TableCell(member.townHallLevel.toString(), alignEnd = true) },
                )
            },
        )
        if (clan.lineup.size > PREVIEW_ROWS) {
            MoreRow(if (expanded) "收起 ⌃" else "展开全部 ${clan.lineup.size} 人 ⌄") { expanded = !expanded }
        }
    }
}

/** 联赛概要：赛季、同组部落与轮次取得情况。 */
@Composable
private fun LeagueSummary(league: LeagueSnapshot, progress: LeagueProgress?) {
    val (year, month) = league.season.split("-").let { (it.getOrNull(0) ?: "") to (it.getOrNull(1)?.toIntOrNull() ?: 0) }
    val withRoster = league.clans.any { it.roster.isNotEmpty() }
    KeyValueList {
        KeyValueRow("赛季", "$year 年 $month 月")
        ListDivider()
        KeyValueRow("同组部落", "${league.clans.size} 个" + if (withRoster) " · 含赛季名单" else "")
        if (progress != null) {
            ListDivider()
            KeyValueRow("已取得轮次", RecordPresenter.rounds(progress.obtained))
            if (progress.missing.isNotEmpty()) {
                ListDivider()
                KeyValueRow("未取得轮次", RecordPresenter.rounds(progress.missing), Palette.Gold)
            }
        }
    }
    when {
        league.viewed == null -> Tip("${league.viewedSkipReason ?: "本次没有取得轮次数据"}；本次只上报了分组与赛季名单。")
        progress?.missing?.isNotEmpty() == true -> Tip("未取得的轮次，可在游戏中点开该轮后再提取一次。")
    }
}

/** 本次取得的一轮：比分与每刀。 */
@Composable
private fun RoundDetail(round: ViewedRound, teamSize: Int) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    SectionHeader("第 ${round.roundNumber} 轮", trailing = "${round.state.label} · ${round.attacks.size} 刀")
    ScoreCard(
        round.clan.stars,
        "${round.clan.name} · 进攻 ${round.clan.attacks}/$teamSize",
        round.opponent.stars,
        "${round.opponent.name} · 进攻 ${round.opponent.attacks}/$teamSize",
    )
    if (round.attacks.isEmpty()) return
    val names = (round.clan.lineup + round.opponent.lineup).associateBy { it.tag }
    val shown = if (expanded) round.attacks else round.attacks.take(PREVIEW_ROWS)
    Column {
        DataTable(
            listOf(
                TableColumn("进攻方 → 防守方", 3f),
                TableColumn("星数", 1f, alignEnd = true),
                TableColumn("摧毁率", 1.2f, alignEnd = true),
                TableColumn("用时", 1f, alignEnd = true),
            ),
            shown.map { attack ->
                val defender = names[attack.defenderTag]
                listOf(
                    {
                        TableCell(
                            names[attack.attackerTag]?.let { "${it.name} · ${it.townHallLevel} 本" } ?: attack.attackerTag,
                            "→ ${defender?.let { "${it.mapPosition}. ${it.name} · ${it.townHallLevel} 本" } ?: attack.defenderTag}",
                        )
                    },
                    { TableCell("${attack.stars}⭐", alignEnd = true) },
                    { TableCell("${attack.destructionPercentage}%", alignEnd = true) },
                    { TableCell(RecordPresenter.duration(attack.durationSeconds), alignEnd = true) },
                )
            },
        )
        if (round.attacks.size > PREVIEW_ROWS) {
            MoreRow(if (expanded) "收起 ⌃" else "展开全部 ${round.attacks.size} 刀 ⌄") { expanded = !expanded }
        }
    }
}

/** 待重传：保存的结果、尝试次数与最后错误。 */
@Composable
private fun Pending(record: ExtractRecord, retrying: Boolean, onDelete: () -> Unit, onRetry: () -> Unit) {
    val failure = record.failure
    val hasServer = !record.serverUrl.isNullOrBlank()
    HeroCard(
        "PENDING · 上传阶段",
        failure?.title ?: "等待重新上传",
        "${RecordPresenter.dayTime(record.createdAtMillis)} · 提取结果已保存在本机。",
        alert = true,
    )
    KeyValueList {
        KeyValueRow("类型", record.kind.label)
        ListDivider()
        KeyValueRow("原服务器", record.serverUrl?.takeIf { it.isNotBlank() } ?: "未记录")
        record.clanTag?.let {
            ListDivider()
            KeyValueClan("部落", record.clanName ?: "", it)
        }
        record.members?.let {
            ListDivider()
            MemberCountRow(it)
        }
        record.war?.let {
            ListDivider()
            KeyValueRow("部落战", "${it.state.label} · 对阵 ${it.opponent.name} · ${it.attacks.size} 刀")
        }
        record.league?.viewed?.let {
            ListDivider()
            KeyValueRow("轮次", "第 ${it.roundNumber} 轮 · ${it.attacks.size} 刀")
        }
        ListDivider()
        KeyValueRow("尝试次数", record.attempts.toString())
        ListDivider()
        KeyValueRow("最后错误", failure?.detail?.get("error") ?: failure?.title ?: "未知", Palette.Lose)
    }
    Tip(when {
        !hasServer -> "此记录缺少原服务器地址，请回到游戏重新提取。"
        failure != null && failure.code in setOf("server_changed", "credential_missing", "rate_limited", "too_many_pending_reports") -> failure.message
        else -> "提取时间较久的数据可能已过时，建议回到游戏重新提取。"
    })
    ButtonRow {
        CnButton("删除此记录", Modifier.weight(1f), ButtonKind.GHOST, onClick = onDelete)
        if (hasServer) CnButton(if (retrying) "上传中…" else "重新上传", Modifier.weight(1f), enabled = !retrying, onClick = onRetry)
    }
}

/** 提取失败或服务器拒绝：原因与排查信息。 */
@Composable
private fun Failed(record: ExtractRecord, onDelete: () -> Unit) {
    val context = LocalContext.current
    val failure = record.failure
    val eyebrow = if (record.status == RecordStatus.REJECTED) "REJECTED · 上传阶段" else "NOT UPLOADED · 提取阶段"
    HeroCard(
        eyebrow,
        failure?.title ?: "未上传",
        "${RecordPresenter.dayTime(record.createdAtMillis)} · ${failure?.message ?: ""}",
        alert = true,
    )
    SectionHeader("排查信息")
    KeyValueList {
        Diagnostics.rows(record, BuildConfig.VERIFIED_GAME_VERSION).forEachIndexed { index, (label, value) ->
            if (index > 0) ListDivider()
            val bad = label == "读到人数" || label == "最后错误"
            KeyValueRow(label, value, if (bad) Palette.Lose else Palette.Ink)
        }
    }
    ButtonRow {
        CnButton("复制排查信息", Modifier.weight(1f), ButtonKind.GHOST) {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(ClipData.newPlainText("排查信息", Diagnostics.text(record, BuildConfig.VERIFIED_GAME_VERSION)))
            Toast.makeText(context, "已复制排查信息", Toast.LENGTH_SHORT).show()
        }
        CnButton("删除此记录", Modifier.weight(1f), ButtonKind.GHOST, onClick = onDelete)
    }
}

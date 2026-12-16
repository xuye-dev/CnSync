package cn.mycac.cnsync.ui.records

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.mycac.cnsync.app.AppContainer
import cn.mycac.cnsync.domain.RecordPresenter
import cn.mycac.cnsync.model.ExtractKind
import cn.mycac.cnsync.model.ExtractRecord
import cn.mycac.cnsync.model.RecordStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 记录筛选。 */
enum class RecordFilter(val label: String) { ALL("全部"), MEMBERS("成员"), WAR("部落战"), LEAGUE("联赛"), FAILED("失败") }

/** 同一天的记录。 */
data class RecordDay(val header: String, val records: List<ExtractRecord>)

/** 记录页状态。 */
data class RecordsState(
    val total: Int = 0,
    val uploaded: Int = 0,
    val retention: Int = 50,
    val filter: RecordFilter = RecordFilter.ALL,
    val days: List<RecordDay> = emptyList(),
)

/** 记录页：汇总、筛选与按天分组。 */
class RecordsViewModel(private val container: AppContainer) : ViewModel() {

    private val filter = MutableStateFlow(RecordFilter.ALL)

    val state: StateFlow<RecordsState> = combine(container.records.records, container.settings.settings, filter) { records, settings, selected ->
        val shown = records.filter { record ->
            when (selected) {
                RecordFilter.ALL -> true
                RecordFilter.MEMBERS -> record.kind == ExtractKind.MEMBERS
                RecordFilter.WAR -> record.kind == ExtractKind.WAR
                RecordFilter.LEAGUE -> record.kind == ExtractKind.LEAGUE
                RecordFilter.FAILED -> record.status != RecordStatus.UPLOADED
            }
        }
        RecordsState(
            total = records.size,
            uploaded = records.count { it.status == RecordStatus.UPLOADED },
            retention = settings.retention,
            filter = selected,
            days = shown.groupBy { RecordPresenter.dayKey(it.createdAtMillis) }
                .map { (_, items) -> RecordDay(RecordPresenter.dayHeader(items.first().createdAtMillis), items) },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecordsState())

    init {
        viewModelScope.launch { container.records.load() }
    }

    /** 切换筛选。 */
    fun select(value: RecordFilter) {
        filter.value = value
    }
}

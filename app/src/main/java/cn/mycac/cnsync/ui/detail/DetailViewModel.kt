package cn.mycac.cnsync.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.mycac.cnsync.app.AppContainer
import cn.mycac.cnsync.domain.LeagueProgress
import cn.mycac.cnsync.model.ExtractRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 记录详情状态；记录被删除或不存在时 record 为空。 */
data class DetailState(
    val loaded: Boolean = false,
    val record: ExtractRecord? = null,
    val progress: LeagueProgress? = null,
    val retrying: Boolean = false,
)

/** 记录详情：展示、重新上传与删除。 */
class DetailViewModel(private val container: AppContainer, private val id: String) : ViewModel() {

    private val retrying = MutableStateFlow(false)

    val state: StateFlow<DetailState> = combine(container.records.records, retrying) { records, busy ->
        val record = records.firstOrNull { it.id == id }
        DetailState(loaded = true, record = record, progress = record?.let { LeagueProgress.of(it, records) }, retrying = busy)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DetailState())

    init {
        viewModelScope.launch { container.records.load() }
    }

    /** 重新上传保存的正文。 */
    fun retry() {
        val record = state.value.record ?: return
        if (retrying.value) return
        retrying.value = true
        viewModelScope.launch {
            container.workflow.retry(record)
            retrying.value = false
        }
    }

    /** 删除本条记录。 */
    fun delete(onDeleted: () -> Unit) {
        viewModelScope.launch {
            container.records.delete(id)
            onDeleted()
        }
    }
}

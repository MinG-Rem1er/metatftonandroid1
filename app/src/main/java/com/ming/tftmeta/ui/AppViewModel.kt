package com.ming.tftmeta.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ming.tftmeta.data.MetaRepository
import com.ming.tftmeta.model.AppLocale
import com.ming.tftmeta.model.TeamComp
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** MVVM bridge: immutable StateFlows down, user actions up. */
class AppViewModel : ViewModel() {

    val catalog: StateFlow<com.ming.tftmeta.model.MetaCatalog> = MetaRepository.catalog
    val comps: StateFlow<List<TeamComp>> = MetaRepository.comps
    val profiles: StateFlow<List<com.ming.tftmeta.model.ChampionProfile>> = MetaRepository.profiles
    val pinnedComp: StateFlow<TeamComp?> = MetaRepository.pinnedComp
    val syncInfo: StateFlow<com.ming.tftmeta.model.SyncInfo> = MetaRepository.syncInfo
    val metaDiff: StateFlow<com.ming.tftmeta.data.MetaDiff?> = MetaRepository.metaDiff
    val locale: StateFlow<AppLocale> = MetaRepository.locale

    fun initialize(context: Context) {
        viewModelScope.launch { MetaRepository.initialize(context.applicationContext) }
    }

    fun refresh(context: Context) {
        viewModelScope.launch { MetaRepository.refresh(context.applicationContext) }
    }

    fun setLocale(value: AppLocale) = MetaRepository.setLocale(value)

    fun clearMetaDiff() = MetaRepository.clearMetaDiff()

    fun pin(comp: TeamComp) = MetaRepository.pin(comp)
}

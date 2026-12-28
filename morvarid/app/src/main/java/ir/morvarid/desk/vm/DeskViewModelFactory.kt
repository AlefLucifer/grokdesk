package ir.morvarid.desk.vm

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import ir.morvarid.desk.AppContainer

class DeskViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(DeskViewModel::class.java)) {
            return DeskViewModel(container.context.applicationContext as Application) as T
        }
        throw IllegalArgumentException("Unknown ViewModel: $modelClass")
    }
}

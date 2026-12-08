package com.marvarid.advisors.data

import com.google.gson.Gson
import com.marvarid.advisors.domain.Account
import com.marvarid.advisors.domain.AppState
import com.marvarid.advisors.domain.Role
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Single source of truth. Every mutation is written through to disk so state
 * survives process death and is shared by the UI and the background monitor.
 *
 * The cloud sync layer (Firestore) is intentionally behind this class: when a
 * google-services.json is provided, a remote mirror can be attached here without
 * touching the screens.
 */
class AppRepository(private val file: File, private val gson: Gson = Gson()) {

    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppState> = _state.asStateFlow()

    val current: AppState get() = _state.value

    @Synchronized
    fun update(block: (AppState) -> AppState): AppState {
        val next = block(_state.value)
        _state.value = next
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(gson.toJson(next))
        }
        return next
    }

    fun newId(): String = UUID.randomUUID().toString()

    private fun load(): AppState {
        val fromDisk = if (file.exists()) {
            runCatching { gson.fromJson(file.readText(), AppState::class.java) }.getOrNull()
        } else null
        val base = fromDisk ?: AppState()
        // Guarantee the head administrator exists, even on first launch or after a reset.
        return if (base.accounts.any { it.role == Role.ADMIN }) base
        else base.copy(accounts = base.accounts + Credentials.adminAccount(System.currentTimeMillis()))
    }
}

/** Authentication and account management. Stateless apart from the repository. */
class AuthService(private val repo: AppRepository) {

    sealed class LoginResult {
        data class Success(val account: Account) : LoginResult()
        data class Failure(val reason: String) : LoginResult()
    }

    /** One form for everyone: the role is read from the account, never chosen by the user. */
    fun login(username: String, password: String): LoginResult {
        val name = username.trim()
        if (name.isEmpty() || password.isEmpty()) return LoginResult.Failure("نام کاربری و رمز را وارد کنید")
        val account = repo.current.accounts.firstOrNull { it.username == name }
            ?: return LoginResult.Failure("نام کاربری یا رمز اشتباه است")
        if (!Credentials.verify(password, account)) return LoginResult.Failure("نام کاربری یا رمز اشتباه است")
        if (!account.active) return LoginResult.Failure("دسترسی این حساب غیرفعال شده است")
        repo.update { it.copy(sessionAccountId = account.id) }
        return LoginResult.Success(account)
    }

    fun logout() {
        repo.update { it.copy(sessionAccountId = null) }
    }

    fun currentAccount(): Account? {
        val id = repo.current.sessionAccountId ?: return null
        return repo.current.accounts.firstOrNull { it.id == id && it.active }
    }

    /** Admin-only: create an advisor account with a display tag. */
    fun createAdvisor(actor: Account, fullName: String, tag: String, username: String, password: String): Result<Account> {
        if (actor.role != Role.ADMIN) return Result.failure(SecurityException("فقط مدیر کل مجاز است"))
        val cleanName = fullName.trim()
        val cleanTag = tag.trim()
        val cleanUser = username.trim()
        return when {
            cleanName.length < 3 -> Result.failure(IllegalArgumentException("نام و نام خانوادگی را کامل وارد کنید"))
            cleanTag.length < 2 -> Result.failure(IllegalArgumentException("تگ اسمی را وارد کنید"))
            cleanUser.length < 3 || cleanUser.contains(' ') -> Result.failure(IllegalArgumentException("نام کاربری نامعتبر است"))
            password.length < 6 -> Result.failure(IllegalArgumentException("رمز عبور حداقل ۶ کاراکتر باشد"))
            repo.current.accounts.any { it.username == cleanUser } ->
                Result.failure(IllegalArgumentException("این نام کاربری قبلاً ثبت شده است"))
            repo.current.accounts.any { it.tag == cleanTag } ->
                Result.failure(IllegalArgumentException("این تگ اسمی قبلاً استفاده شده است"))
            else -> {
                val account = Credentials.newAccount(
                    id = repo.newId(),
                    username = cleanUser,
                    password = password,
                    fullName = cleanName,
                    tag = cleanTag,
                    now = System.currentTimeMillis(),
                )
                repo.update { it.copy(accounts = it.accounts + account) }
                Result.success(account)
            }
        }
    }

    fun setActive(actor: Account, targetId: String, active: Boolean): Result<Unit> {
        if (actor.role != Role.ADMIN) return Result.failure(SecurityException("فقط مدیر کل مجاز است"))
        val target = repo.current.accounts.firstOrNull { it.id == targetId }
            ?: return Result.failure(IllegalArgumentException("حساب پیدا نشد"))
        if (target.role == Role.ADMIN) return Result.failure(IllegalStateException("حساب مدیر کل غیرفعال نمی‌شود"))
        repo.update { s ->
            s.copy(accounts = s.accounts.map { if (it.id == targetId) it.copy(active = active) else it })
        }
        return Result.success(Unit)
    }

    /** Deletes an advisor. Their records stay, attributed to the tag they were created with. */
    fun deleteAdvisor(actor: Account, targetId: String): Result<Unit> {
        if (actor.role != Role.ADMIN) return Result.failure(SecurityException("فقط مدیر کل مجاز است"))
        val target = repo.current.accounts.firstOrNull { it.id == targetId }
            ?: return Result.failure(IllegalArgumentException("حساب پیدا نشد"))
        if (target.role == Role.ADMIN) return Result.failure(IllegalStateException("حساب مدیر کل حذف نمی‌شود"))
        repo.update { s ->
            s.copy(
                accounts = s.accounts.filterNot { it.id == targetId },
                sessionAccountId = if (s.sessionAccountId == targetId) null else s.sessionAccountId,
            )
        }
        return Result.success(Unit)
    }
}

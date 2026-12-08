package com.marvarid.advisors.data

import com.marvarid.advisors.domain.Role
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CredentialsAndAuthTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val adminPassword = "@\$.Pooria2610.\$@"

    private fun service(): Pair<AppRepository, AuthService> {
        val repo = AppRepository(File(tmp.root, "state.json"))
        return repo to AuthService(repo)
    }

    private fun loginAdmin(auth: AuthService) =
        (auth.login(Credentials.ADMIN_USERNAME, adminPassword) as AuthService.LoginResult.Success).account

    @Test
    fun adminHashMatchesConfiguredPasswordOnly() {
        val admin = Credentials.adminAccount(0L)
        assertTrue(Credentials.verify(adminPassword, admin))
        assertFalse(Credentials.verify("wrong", admin))
        assertEquals("@\$.Pooria2610.\$@", Credentials.ADMIN_USERNAME)
    }

    @Test
    fun saltedHashesDiffer() {
        val a = Credentials.newAccount("1", "ali", "secret1", "Ali", "علی", 0L)
        val b = Credentials.newAccount("2", "ali2", "secret1", "Ali", "علی۲", 0L)
        assertNotEquals(a.passwordHashHex, b.passwordHashHex)
        assertTrue(Credentials.verify("secret1", a))
    }

    @Test
    fun singleLoginDetectsRoleFromAccount() {
        val (_, auth) = service()
        val admin = auth.login(Credentials.ADMIN_USERNAME, adminPassword)
        assertTrue(admin is AuthService.LoginResult.Success)
        assertEquals(Role.ADMIN, (admin as AuthService.LoginResult.Success).account.role)
        auth.logout()
        assertTrue(auth.login(Credentials.ADMIN_USERNAME, "bad") is AuthService.LoginResult.Failure)
    }

    @Test
    fun adminCreatesAdvisorWhoCannotCreateAdvisors() {
        val (_, auth) = service()
        val admin = loginAdmin(auth)
        assertTrue(auth.createAdvisor(admin, "علی احمدی", "علی", "ali", "secret1").isSuccess)

        // duplicate tag, duplicate username and short password are rejected
        assertTrue(auth.createAdvisor(admin, "رضا کریمی", "علی", "reza", "secret1").isFailure)
        assertTrue(auth.createAdvisor(admin, "رضا کریمی", "رضا", "ali", "secret1").isFailure)
        assertTrue(auth.createAdvisor(admin, "رضا کریمی", "رضا", "reza", "123").isFailure)

        val advisor = (auth.login("ali", "secret1") as AuthService.LoginResult.Success).account
        assertEquals(Role.ADVISOR, advisor.role)
        assertTrue(auth.createAdvisor(advisor, "x y z", "zz", "zzz", "secret1").isFailure)
    }

    @Test
    fun deactivatedAdvisorCannotLogin() {
        val (_, auth) = service()
        val admin = loginAdmin(auth)
        val advisor = auth.createAdvisor(admin, "علی احمدی", "علی", "ali", "secret1").getOrThrow()
        assertTrue(auth.setActive(admin, advisor.id, false).isSuccess)
        assertTrue(auth.login("ali", "secret1") is AuthService.LoginResult.Failure)
        assertTrue(auth.setActive(admin, advisor.id, true).isSuccess)
        assertTrue(auth.login("ali", "secret1") is AuthService.LoginResult.Success)
    }

    @Test
    fun adminAccountCannotBeDeactivatedOrDeleted() {
        val (_, auth) = service()
        val admin = loginAdmin(auth)
        assertTrue(auth.setActive(admin, admin.id, false).isFailure)
        assertTrue(auth.deleteAdvisor(admin, admin.id).isFailure)
    }

    @Test
    fun stateSurvivesReload() {
        val file = File(tmp.root, "persist.json")
        val auth = AuthService(AppRepository(file))
        val admin = loginAdmin(auth)
        auth.createAdvisor(admin, "علی احمدی", "علی", "ali", "secret1")
        assertEquals(2, AppRepository(file).current.accounts.size)
    }
}

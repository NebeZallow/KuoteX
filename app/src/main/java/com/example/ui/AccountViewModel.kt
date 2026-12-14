package com.example.ui

import com.example.auth.FirebaseAuthManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

// Mocking Supabase and FCM for compilation without adding heavy dependencies
object SupabaseMock {
    
    // In-memory mock data
    var mockFirstName = "SARATOSHI"
    var mockLastName = "NARIMOTO"
    var mockBio = "✨Занимаюсь дизайном карточек товаров и вайбкодингом, это моё хобби✨"
    var mockUsername = "CreepsyDear"
    var mockBirthDate = "21 июн. 2005"
    var mockAvatarUrl: String? = null
    var mockSocialLinks = mapOf(
        "telegram" to "https://t.me/CreepsyDear",
        "github" to "https://github.com/CreepsyDear"
    )

    object Auth {
        suspend fun deleteAccount(): Result<Unit> {
            delay(1500)
            // In a real app we'd wipe the state, but here it's just a mock
            return Result.success(Unit)
        }
    }

    object Database {
        suspend fun updateProfile(firstName: String, lastName: String, bio: String, birthDate: String, username: String): Result<Unit> {
            delay(1000)
            mockFirstName = firstName
            mockLastName = lastName
            mockBio = bio
            mockBirthDate = birthDate
            mockUsername = username
            return Result.success(Unit)
        }
        
        suspend fun checkUsername(username: String): Boolean {
            delay(500)
            return username != "admin" && username != "telegram"
        }
        
        suspend fun updateAvatar(url: String): Result<Unit> {
            delay(1000)
            mockAvatarUrl = url
            return Result.success(Unit)
        }
        
        suspend fun updateSocialLinks(links: Map<String, String>): Result<Unit> {
            delay(1000)
            mockSocialLinks = links
            return Result.success(Unit)
        }
        
        fun getProfile(): AccountState {
            return AccountState(
                firstName = mockFirstName,
                lastName = mockLastName,
                bio = mockBio,
                username = mockUsername,
                birthDate = mockBirthDate,
                avatarUrl = mockAvatarUrl,
                socialLinks = mockSocialLinks,
                isInitialLoading = false
            )
        }
    }
}

data class AccountState(
    val firstName: String = "",
    val lastName: String = "",
    val bio: String = "",
    val username: String = "",
    val birthDate: String = "",
    val avatarUrl: String? = null,
    val socialLinks: Map<String, String> = emptyMap(),
    val isLoading: Boolean = false,
    val isInitialLoading: Boolean = true,
    val error: String? = null,
    val isSuccess: Boolean = false
)


class AccountViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(AccountState())
    val uiState: StateFlow<AccountState> = _uiState.asStateFlow()
    
    private val _usernameAvailable = MutableStateFlow<Boolean?>(null)
    val usernameAvailable: StateFlow<Boolean?> = _usernameAvailable.asStateFlow()

    private var lastSavedState: AccountState? = null
    
    private var repository: com.example.data.MessengerRepository? = null
    private var activeAccountId: String? = null

    fun setRepository(repo: com.example.data.MessengerRepository) {
        this.repository = repo
    }

    fun initialize(account: com.example.ui.UserAccount?) {
        if (account == null) return
        activeAccountId = account.id
        val parts = account.displayName.split(" ", limit = 2)
        val firstName = parts.getOrElse(0) { "" }
        val lastName = parts.getOrElse(1) { "" }
        val profile = AccountState(
            firstName = firstName,
            lastName = lastName,
            bio = account.bio,
            username = account.username,
            avatarUrl = account.profilePicUrl,
            isInitialLoading = false,
            birthDate = account.dateOfBirth,
            socialLinks = if (account.socialMedia.isNotBlank()) mapOf("telegram" to account.socialMedia) else emptyMap()
        )
        lastSavedState = profile
        _uiState.value = profile
    }

    fun hasUnsavedChanges(firstName: String, lastName: String, bio: String, socialLinks: Map<String, String>): Boolean {
        val currentSaved = lastSavedState ?: _uiState.value
        return firstName != currentSaved.firstName ||
               lastName != currentSaved.lastName ||
               bio != currentSaved.bio ||
               socialLinks != currentSaved.socialLinks
    }

    fun updateProfileData(firstName: String, lastName: String, bio: String, socialLinks: Map<String, String>) {
        val previousState = _uiState.value
        val newState = previousState.copy(
            firstName = firstName, 
            lastName = lastName, 
            bio = bio,
            socialLinks = socialLinks,
            isSuccess = false,
            error = null
        )
        
        // Optimistic UI update
        _uiState.value = newState

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            
            try {
                val displayName = listOf(newState.firstName, newState.lastName)
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                
                val socialMediaStr = newState.socialLinks.values.firstOrNull() ?: ""

                activeAccountId?.let { id ->
                    repository?.updateProfile(
                        id, 
                        newState.username, 
                        displayName, 
                        newState.bio, 
                        newState.avatarUrl ?: "", 
                        "",
                        newState.birthDate,
                        socialMediaStr
                    )
                }
                
                val finalState = newState.copy(isLoading = false, isSuccess = true)
                lastSavedState = finalState
                _uiState.value = finalState
            } catch (e: Exception) {
                // Rollback on failure
                _uiState.value = previousState.copy(
                    isLoading = false,
                    error = e.message ?: "Ошибка сохранения"
                )
            }
        }
    }
    
    fun resetSuccessFlag() {
        _uiState.value = _uiState.value.copy(isSuccess = false)
    }

    
    fun saveProfile() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null, isSuccess = false)
            val currentState = _uiState.value
            try {
                val displayName = listOf(currentState.firstName, currentState.lastName)
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                
                val socialMediaStr = currentState.socialLinks.values.firstOrNull() ?: ""

                activeAccountId?.let { id ->
                    repository?.updateProfile(
                        id, 
                        currentState.username, 
                        displayName, 
                        currentState.bio, 
                        currentState.avatarUrl ?: "", 
                        "",
                        currentState.birthDate,
                        socialMediaStr
                    )
                }

                _uiState.value = _uiState.value.copy(isLoading = false, isSuccess = true)
                lastSavedState = _uiState.value
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(isLoading = false, error = e.message)
            }
        }
    }

    fun updateBirthDate(date: String) {
        _uiState.value = _uiState.value.copy(birthDate = date)
        saveProfile()
    }
    
    fun updateAvatar(url: String) {
        _uiState.value = _uiState.value.copy(avatarUrl = url, isSuccess = false)
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            try {
                val currentState = _uiState.value
                val displayName = listOf(currentState.firstName, currentState.lastName).filter { it.isNotBlank() }.joinToString(" ")
                val socialMediaStr = currentState.socialLinks.values.firstOrNull() ?: ""
                
                activeAccountId?.let { id ->
                    repository?.updateProfile(
                        id, 
                        currentState.username, 
                        displayName, 
                        currentState.bio, 
                        url, 
                        "",
                        currentState.birthDate,
                        socialMediaStr
                    )
                }
                _uiState.value = _uiState.value.copy(isLoading = false, isSuccess = true)
                lastSavedState = _uiState.value
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(isLoading = false, error = e.message)
            }
        }
    }
    


    fun deleteAccount(onSuccess: () -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            FirebaseAuthManager.signOut()
            activeAccountId?.let { id ->
                repository?.deleteAccount(id)
            }
            _uiState.value = _uiState.value.copy(isLoading = false)
            onSuccess()
        }
    }
    


    fun checkUsername(username: String) {
        if (username.length < 5) {
            _usernameAvailable.value = false
            return
        }
        viewModelScope.launch {
            val available = SupabaseMock.Database.checkUsername(username)
            _usernameAvailable.value = available
        }
    }
    
    fun saveUsername(newUsername: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        if (_usernameAvailable.value == true) {
            _uiState.value = _uiState.value.copy(username = newUsername)
            saveProfile()
            onSuccess()
        } else {
            onError("Имя пользователя недоступно")
        }
    }
}

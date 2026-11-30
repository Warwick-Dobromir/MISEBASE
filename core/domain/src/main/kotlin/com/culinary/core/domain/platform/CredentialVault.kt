package com.culinary.core.domain.platform

/** Device-bound secure storage for authentication secrets; never backed by Room or app logs. */
interface CredentialVault {
    fun save(accessToken: String, refreshToken: String)
    fun accessToken(): String?
    fun refreshToken(): String?
    fun clear()
}

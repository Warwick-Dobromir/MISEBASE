package com.culinary.identity

object IdentityRoutes {
    const val PROFILE = "settings/profile"
    const val ORGANIZATION = "settings/organization"
    const val WORKSPACE = "settings/workspace"
    const val CONTACTS = "settings/contacts"

    fun matches(route: String?): Boolean =
        route == PROFILE || route == ORGANIZATION || route == WORKSPACE || route == CONTACTS
}

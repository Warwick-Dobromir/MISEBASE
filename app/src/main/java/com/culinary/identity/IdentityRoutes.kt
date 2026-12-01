package com.culinary.identity

object IdentityRoutes {
    const val PROFILE = "settings/profile"
    const val ORGANIZATION = "settings/organization"
    const val WORKSPACE = "settings/workspace"
    const val CONTACTS = "settings/contacts"
    const val NOTIFICATIONS = "settings/work-notifications"
    const val TASKS = "settings/pending-tasks"

    fun matches(route: String?): Boolean =
        route == PROFILE || route == ORGANIZATION || route == WORKSPACE || route == CONTACTS || route == NOTIFICATIONS || route == TASKS
}

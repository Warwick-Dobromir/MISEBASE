package com.culinary.identity

object IdentityRoutes {
    const val PROFILE = "settings/profile"
    const val ORGANIZATION = "settings/organization"
    const val EMPLOYEES = "settings/employees"
    const val ROLES = "settings/roles"
    const val WORKSPACE = "settings/workspace"
    const val CONTACTS = "settings/contacts"
    const val NOTIFICATIONS = "settings/work-notifications"
    const val TASKS = "settings/pending-tasks"
    const val LEAVE_SHIFT_APPROVALS = "settings/leave-shift-approvals"

    fun matches(route: String?): Boolean =
        route == PROFILE ||
            route == ORGANIZATION ||
            route == EMPLOYEES ||
            route == ROLES ||
            route == WORKSPACE ||
            route == CONTACTS ||
            route == NOTIFICATIONS ||
            route == TASKS ||
            route == LEAVE_SHIFT_APPROVALS
}

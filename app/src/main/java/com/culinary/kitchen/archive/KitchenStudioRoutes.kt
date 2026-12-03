package com.culinary.kitchen.archive

const val KITCHEN_STUDIO_KIND_ARG: String = "studioKind"
const val KITCHEN_STUDIO_ID_ARG: String = "studioId"

const val KITCHEN_STUDIO_NEW_ROUTE: String =
    "kitchen/studio/{$KITCHEN_STUDIO_KIND_ARG}/new"
const val KITCHEN_STUDIO_DETAIL_ROUTE: String =
    "kitchen/studio/{$KITCHEN_STUDIO_KIND_ARG}/{$KITCHEN_STUDIO_ID_ARG}"
const val KITCHEN_STUDIO_EDIT_ROUTE: String =
    "kitchen/studio/{$KITCHEN_STUDIO_KIND_ARG}/{$KITCHEN_STUDIO_ID_ARG}/edit"

fun kitchenStudioNewRoute(kind: String): String = "kitchen/studio/$kind/new"

fun kitchenStudioDetailRoute(
    kind: String,
    id: String,
): String = "kitchen/studio/$kind/$id"

fun kitchenStudioEditRoute(
    kind: String,
    id: String,
): String = "kitchen/studio/$kind/$id/edit"

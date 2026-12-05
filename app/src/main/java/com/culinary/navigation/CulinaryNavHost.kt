@file:Suppress("TooManyFunctions") // 导航图按功能域拆分 composable，集中注册必然超过函数阈值

package com.culinary.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.dialog
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.culinary.R
import com.culinary.chat.ChatDetailRoute
import com.culinary.chat.ChatRoute
import com.culinary.cooking.CookingModeRoute
import com.culinary.cooking.CookingRoute
import com.culinary.cooking.CookingSource
import com.culinary.core.data.kitchen.KitchenArchiveEntry
import com.culinary.core.data.kitchen.KitchenArchiveKind
import com.culinary.core.data.kitchen.KitchenReferenceType
import com.culinary.core.designsystem.component.CulinaryIconButton
import com.culinary.core.designsystem.icon.CulinaryIcons
import com.culinary.core.domain.model.KitchenRecordKind
import com.culinary.feature.ingredients.IngredientDetailRoute
import com.culinary.feature.ingredients.IngredientEditorRoute
import com.culinary.feature.ingredients.IngredientsRoute
import com.culinary.feature.ingredients.IngredientsRoutes
import com.culinary.feature.inventory.ArchiveDetailRoute
import com.culinary.feature.inventory.ArchiveDetailViewModel
import com.culinary.feature.inventory.ArchiveEditRoute
import com.culinary.feature.inventory.ArchiveListRoute
import com.culinary.feature.inventory.BarcodePoolRoute
import com.culinary.feature.inventory.BatchDetailRoute
import com.culinary.feature.inventory.BatchHistoryRoute
import com.culinary.feature.inventory.BatchListRoute
import com.culinary.feature.inventory.CategoryManageRoute
import com.culinary.feature.inventory.ExpiryActionRoute
import com.culinary.feature.inventory.FreezeRoute
import com.culinary.feature.inventory.InventoryCategoryRoute
import com.culinary.feature.inventory.InventoryDetailRoute
import com.culinary.feature.inventory.InventoryHomeRoute
import com.culinary.feature.inventory.InventoryLedgerRoute
import com.culinary.feature.inventory.InventoryManagementRoute
import com.culinary.feature.inventory.InventoryRoutes
import com.culinary.feature.inventory.IssueRoute
import com.culinary.feature.inventory.LedgerV9Route
import com.culinary.feature.inventory.LocationRoute
import com.culinary.feature.inventory.PendingStockRoute
import com.culinary.feature.inventory.PrintPreviewRoute
import com.culinary.feature.inventory.ReceiptRoute
import com.culinary.feature.inventory.RecycleRoute
import com.culinary.feature.inventory.RequirementPlanRoute
import com.culinary.feature.inventory.RulesRoute
import com.culinary.feature.inventory.StockMovementRoute
import com.culinary.feature.inventory.StocktakeRoute
import com.culinary.feature.inventory.TemporaryRoute
import com.culinary.feature.recipes.RecipeDetailRoute
import com.culinary.feature.recipes.RecipeEditorRoute
import com.culinary.feature.recipes.RecipesRoute
import com.culinary.feature.recipes.RecipesRoutes
import com.culinary.feature.sauces.SauceDetailRoute
import com.culinary.feature.sauces.SauceEditorRoute
import com.culinary.feature.sauces.SaucesRoute
import com.culinary.feature.sauces.SaucesRoutes
import com.culinary.feature.scan.ArchiveBarcodeScanRoute
import com.culinary.feature.scan.ScanRoute
import com.culinary.frontoffice.FRONT_OFFICE_HOME_ROUTE
import com.culinary.frontoffice.FRONT_OFFICE_ORDERS_ROUTE
import com.culinary.frontoffice.FRONT_OFFICE_SERVICE_ROUTE
import com.culinary.frontoffice.FRONT_OFFICE_TABLES_ROUTE
import com.culinary.frontoffice.FrontOfficeHomeRoute
import com.culinary.frontoffice.FrontOfficeModuleRoute
import com.culinary.frontoffice.FrontOfficeRoutes
import com.culinary.home.HOME_PLACEHOLDER_ROUTE
import com.culinary.home.HOME_PLACEHOLDER_SECTION_ARG
import com.culinary.home.HOME_PURCHASE_DETAIL_ROUTE
import com.culinary.home.HOME_PURCHASE_ID_ARG
import com.culinary.home.HOME_TIMER_ROUTE
import com.culinary.home.HomePlaceholderRoute
import com.culinary.home.HomePlaceholderSection
import com.culinary.home.HomeRoute
import com.culinary.home.HomeTimerRoute
import com.culinary.home.PurchaseCreateRoute
import com.culinary.home.PurchaseDetailRoute
import com.culinary.home.PurchaseListRoute
import com.culinary.home.TimerOverlayService
import com.culinary.home.homePurchaseDetailRoute
import com.culinary.identity.IdentityContactsRoute
import com.culinary.identity.IdentityEmployeesRoute
import com.culinary.identity.IdentityOrganizationRoute
import com.culinary.identity.IdentityProfileRoute
import com.culinary.identity.IdentityRolesRoute
import com.culinary.identity.IdentityRoutes
import com.culinary.identity.IdentityWorkspaceRoute
import com.culinary.kitchen.KitchenRoute
import com.culinary.kitchen.archive.ArchiveLibraryRoute
import com.culinary.kitchen.archive.KITCHEN_REFERENCE_DETAIL_ROUTE
import com.culinary.kitchen.archive.KITCHEN_REFERENCE_EDIT_ROUTE
import com.culinary.kitchen.archive.KITCHEN_REFERENCE_ID_ARG
import com.culinary.kitchen.archive.KITCHEN_REFERENCE_KIND_ARG
import com.culinary.kitchen.archive.KITCHEN_REFERENCE_NEW_ROUTE
import com.culinary.kitchen.archive.KITCHEN_STUDIO_DETAIL_ROUTE
import com.culinary.kitchen.archive.KITCHEN_STUDIO_EDIT_ROUTE
import com.culinary.kitchen.archive.KITCHEN_STUDIO_ID_ARG
import com.culinary.kitchen.archive.KITCHEN_STUDIO_KIND_ARG
import com.culinary.kitchen.archive.KITCHEN_STUDIO_NEW_ROUTE
import com.culinary.kitchen.archive.KitchenArchiveSection
import com.culinary.kitchen.archive.KitchenReferenceDetailRoute
import com.culinary.kitchen.archive.KitchenReferenceEditorRoute
import com.culinary.kitchen.archive.KitchenStudioRecordRoute
import com.culinary.kitchen.archive.kitchenReferenceDetailRoute
import com.culinary.kitchen.archive.kitchenReferenceEditRoute
import com.culinary.kitchen.archive.kitchenReferenceNewRoute
import com.culinary.kitchen.archive.kitchenReferenceTypeFromRoute
import com.culinary.kitchen.archive.kitchenStudioDetailRoute
import com.culinary.kitchen.archive.kitchenStudioEditRoute
import com.culinary.kitchen.archive.kitchenStudioNewRoute
import com.culinary.kitchen.archive.toArchiveSection
import com.culinary.kitchen.archive.toReferenceType
import com.culinary.plans.AddPlanRoute
import com.culinary.plans.AllPlansRoute
import com.culinary.plans.PlanDetailRoute
import com.culinary.plans.PlanRecycleBinRoute
import com.culinary.plans.planDetailRoute
import com.culinary.plans.planEditRoute
import com.culinary.settings.LeaveShiftApprovalRoute
import com.culinary.settings.PendingTasksRoute
import com.culinary.settings.ScheduleManagementRoute
import com.culinary.settings.SettingsRoute
import com.culinary.settings.UnitManagementRoute
import com.culinary.settings.WorkNotificationsRoute

/**
 * 应用导航外壳。
 *
 * 底部五项：首页 / 厨房 / 扫码 / 库存 / 我的。
 * 厨房一级页自带品牌头；六个资料库页面保留底栏并显示“返回 + 厨房”顶栏。
 */
@Suppress("LongMethod", "CyclomaticComplexMethod", "ComplexCondition")
@Composable
fun CulinaryNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    val context = LocalContext.current
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val topLevel = CulinaryDestination.forRoute(currentRoute)
    val isHome = currentRoute == HOME_ROUTE
    val isHomeTimer = currentRoute == HOME_TIMER_ROUTE
    val isKitchen = currentRoute == LIBRARY_ROUTE
    val isKitchenArchive = currentRoute == LIBRARY_TAB_ROUTE
    val isInventoryCategory = currentRoute == InventoryRoutes.CATEGORY
    val isInventoryArchiveEditor = currentRoute == InventoryRoutes.ARCHIVE_EDIT
    val isSauceEditor = currentRoute == SaucesRoutes.EDIT
    val isRecipeEditor = currentRoute == RecipesRoutes.EDIT
    val isCooking = currentRoute == CookingRoute.ROUTE
    val isIdentitySubroute = IdentityRoutes.matches(currentRoute) || currentRoute == SCHEDULE_MANAGEMENT_ROUTE
    val ownsTopBar =
        currentRoute == SaucesRoutes.DETAIL ||
            currentRoute == IngredientsRoutes.DETAIL ||
            currentRoute == IngredientsRoutes.EDIT ||
            currentRoute == RecipesRoutes.DETAIL ||
            currentRoute == InventoryRoutes.ARCHIVE ||
            currentRoute == SCHEDULE_MANAGEMENT_ROUTE ||
            currentRoute == "home/purchases/new" ||
            currentRoute == "home/purchases" ||
            currentRoute?.startsWith("home/purchases/") == true
    val isFrontOffice = FrontOfficeRoutes.matches(currentRoute)
    val showBottomBar = topLevel != null || isFrontOffice || isIdentitySubroute
    val frontOfficeWorkspace = rememberSaveable { mutableStateOf(false) }
    val archiveSorting = remember { mutableStateOf(false) }
    val archiveBackLabel = remember { mutableStateOf("厨房") }
    val locationActionIsDetail = remember { mutableStateOf(false) }
    val locationActionClick = remember { mutableStateOf<() -> Unit>({}) }
    LaunchedEffect(currentRoute) {
        when {
            isFrontOffice -> frontOfficeWorkspace.value = true
            currentRoute == SETTINGS_ROUTE || currentRoute?.startsWith("settings/") == true -> Unit
            else -> frontOfficeWorkspace.value = false
        }
        if (currentRoute != LIBRARY_TAB_ROUTE) {
            archiveSorting.value = false
            archiveBackLabel.value = "厨房"
        }
        if (currentRoute == HOME_TIMER_ROUTE) {
            TimerOverlayService.hideOverlay(context)
        }
    }
    val detailContext =
        when (currentRoute) {
            SaucesRoutes.DETAIL -> "酱汁"
            IngredientsRoutes.DETAIL -> "食材"
            RecipesRoutes.DETAIL -> "菜谱"
            KITCHEN_STUDIO_DETAIL_ROUTE,
            KITCHEN_STUDIO_EDIT_ROUTE,
            KITCHEN_STUDIO_NEW_ROUTE,
            ->
                when (backStackEntry?.arguments?.getString(KITCHEN_STUDIO_KIND_ARG)) {
                    "COCKTAIL" -> "调酒"
                    "SEASONAL_MENU" -> "当季菜单"
                    "HISTORICAL_MENU" -> "历史菜单"
                    else -> "厨房"
                }
            CHAT_ROUTE, CHAT_DETAIL_ROUTE -> "内部通讯"
            KITCHEN_REFERENCE_DETAIL_ROUTE ->
                when (
                    backStackEntry?.arguments?.getString(KITCHEN_REFERENCE_KIND_ARG)
                ) {
                    "TECHNIQUE", "technique" -> "烹饪技术"
                    "PRODUCTION_STANDARD", "production-standard" -> "制作标准"
                    "STORAGE_STANDARD", "storage-standard" -> "储存标准"
                    else -> "厨房"
                }
            InventoryRoutes.MANUAL_RECEIPT, InventoryRoutes.RECEIPT, InventoryRoutes.PURCHASE ->
                "INVENTORY / STOCK IN"
            else -> null
        }

    // 冷启动（新进程）一律回到首页；同一进程内的旋转/重建仍保留用户当前路由。
    val activity = context as? com.culinary.MainActivity
    LaunchedEffect(navController, activity?.timerNavigationRequest, activity?.expiryNavigationRequest) {
        if (NavigationProcessState.markStarted()) {
            navController.resetToHomeIfRestored()
        }
        if (activity?.intent?.getBooleanExtra(
                TimerOverlayService.EXTRA_OPEN_TIMER,
                false,
            ) == true
        ) {
            navController.navigate(HOME_TIMER_ROUTE) { launchSingleTop = true }
            activity.intent.removeExtra(TimerOverlayService.EXTRA_OPEN_TIMER)
        }
        if (activity?.intent?.getBooleanExtra("open_inventory_expiry_action", false) == true) {
            navController.navigate(InventoryRoutes.expiryAction()) { launchSingleTop = true }
            activity.intent.removeExtra("open_inventory_expiry_action")
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            // 首页、厨房首页、六库目录与酱汁编辑器都自带品牌/操作顶栏。
            if (
                (!showBottomBar || isKitchenArchive) &&
                !isHome &&
                !isKitchen &&
                !isKitchenArchive &&
                !isInventoryCategory &&
                !isInventoryArchiveEditor &&
                !isSauceEditor &&
                !isRecipeEditor &&
                !isCooking &&
                !isHomeTimer &&
                !ownsTopBar
            ) {
                Column {
                    AppTopBar(
                        topLevel = topLevel,
                        showBack = (!showBottomBar && currentRoute != null) || isKitchenArchive,
                        title =
                            if (isKitchenArchive) {
                                archiveBackLabel.value
                            } else {
                                detailContext
                            },
                        onOpenHome = { navController.openHome() },
                        isLocationRoute = currentRoute == InventoryRoutes.LOCATIONS,
                        locationActionIsDetail = locationActionIsDetail.value,
                        onLocationAction = { locationActionClick.value() },
                        onBack = {
                            if (currentRoute == InventoryRoutes.LOCATIONS && activity != null) {
                                activity.onBackPressedDispatcher.onBackPressed()
                            } else {
                                navController.popBackStack()
                            }
                        },
                    )
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
        },
        bottomBar = {
            if (showBottomBar && !(isKitchenArchive && archiveSorting.value)) {
                CulinaryBottomBar(
                    currentRoute = if (isIdentitySubroute) SETTINGS_ROUTE else currentRoute,
                    frontOfficeWorkspace = frontOfficeWorkspace.value,
                    onSelect = { route -> navController.navigateToTopLevel(route) },
                )
            }
        },
    ) { padding ->
        AppNavGraph(
            navController = navController,
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .imePadding(),
            onArchiveSortingChanged = { archiveSorting.value = it },
            onArchiveBackLabelChanged = { archiveBackLabel.value = it },
            onLocationTopBarActionChanged = { isDetail, action ->
                locationActionIsDetail.value = isDetail
                locationActionClick.value = action
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppTopBar(
    topLevel: CulinaryDestination?,
    showBack: Boolean,
    onOpenHome: () -> Unit,
    onBack: () -> Unit,
    title: String? = null,
    isLocationRoute: Boolean = false,
    locationActionIsDetail: Boolean = false,
    onLocationAction: () -> Unit = {},
) {
    val titleContent: @Composable () -> Unit = {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    val navigationContent: @Composable () -> Unit = {
        when {
            showBack ->
                CulinaryIconButton(
                    icon = CulinaryIcons.Back,
                    contentDescription = stringResource(R.string.action_back),
                    onClick = onBack,
                )
            topLevel != null ->
                CulinaryIconButton(
                    icon = CulinaryIcons.ChefHat,
                    contentDescription = stringResource(R.string.home_brand_home),
                    onClick = onOpenHome,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
        }
    }
    if (title == "INVENTORY / STOCK IN") {
        CenterAlignedTopAppBar(
            title = titleContent,
            navigationIcon = navigationContent,
            actions = {
                if (isLocationRoute) {
                    if (locationActionIsDetail) {
                        androidx.compose.material3.IconButton(onClick = onLocationAction) {
                            androidx.compose.material3.Icon(
                                com.culinary.core.designsystem.icon.CulinaryIcons.Settings,
                                contentDescription = "库位管理",
                            )
                        }
                    } else {
                        androidx.compose.material3.TextButton(onClick = onLocationAction) {
                            Text("＋ 新建库位", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            },
            colors =
                TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
        )
    } else {
        TopAppBar(
            title = {
                if (!title.isNullOrBlank()) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            },
            navigationIcon = navigationContent,
            actions = {
                if (isLocationRoute) {
                    if (locationActionIsDetail) {
                        androidx.compose.material3.IconButton(onClick = onLocationAction) {
                            androidx.compose.material3.Icon(
                                com.culinary.core.designsystem.icon.CulinaryIcons.Settings,
                                contentDescription = "库位管理",
                            )
                        }
                    } else {
                        androidx.compose.material3.TextButton(onClick = onLocationAction) {
                            Text("＋ 新建库位", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            },
            colors =
                TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
        )
    }
}

@Composable
private fun AppNavGraph(
    navController: NavHostController,
    modifier: Modifier = Modifier,
    onArchiveSortingChanged: (Boolean) -> Unit,
    onArchiveBackLabelChanged: (String) -> Unit,
    onLocationTopBarActionChanged: (Boolean, () -> Unit) -> Unit,
) {
    NavHost(
        navController = navController,
        startDestination = APP_START_ROUTE,
        modifier = modifier,
        enterTransition = {
            if (targetState.destination.route == InventoryRoutes.ISSUE) {
                slideInVertically(initialOffsetY = { -it }, animationSpec = tween(260))
            } else {
                fadeIn(animationSpec = tween(durationMillis = 160))
            }
        },
        exitTransition = {
            if (initialState.destination.route == InventoryRoutes.ISSUE) {
                slideOutVertically(targetOffsetY = { -it }, animationSpec = tween(220))
            } else {
                fadeOut(animationSpec = tween(durationMillis = 120))
            }
        },
        popEnterTransition = {
            if (initialState.destination.route == InventoryRoutes.ISSUE) {
                slideInVertically(initialOffsetY = { -it }, animationSpec = tween(220))
            } else {
                fadeIn(animationSpec = tween(durationMillis = 160))
            }
        },
        popExitTransition = {
            if (targetState.destination.route == InventoryRoutes.ISSUE) {
                slideOutVertically(targetOffsetY = { -it }, animationSpec = tween(220))
            } else {
                fadeOut(animationSpec = tween(durationMillis = 120))
            }
        },
    ) {
        homeGraph(navController)
        frontOfficeGraph(navController)
        homeTimerGraph(navController)
        planGraph(navController)
        homePlaceholderGraph(navController)
        kitchenReferenceGraph(navController)
        libraryGraph(navController, onArchiveSortingChanged, onArchiveBackLabelChanged)
        kitchenStudioGraph(navController)
        sauceGraph(navController)
        ingredientGraph(navController)
        recipeGraph(navController)
        cookingGraph(navController)
        inventoryGraph(navController, onLocationTopBarActionChanged)
        scanGraph(navController)
        settingsGraph(navController)
    }
}

private fun NavGraphBuilder.homeGraph(navController: NavHostController) {
    composable(HOME_ROUTE) {
        HomeRoute(
            onOpenTimer = { navController.navigate(HOME_TIMER_ROUTE) },
            onSwitchToFrontOffice = { navController.navigateToTopLevel(FRONT_OFFICE_HOME_ROUTE) },
            onOpenInventory = { navController.navigateToTopLevel(INVENTORY_ROUTE) },
            onOpenExpiryAction = { navController.navigate(InventoryRoutes.expiryAction()) },
            onOpenAllPlans = { navController.navigate(ALL_PLANS_ROUTE) },
            onAddPlan = { navController.navigate(PLAN_ADD_ROUTE) },
            onOpenPlan = { planId -> navController.navigate("home/plans/detail/$planId") },
            onNewPurchase = { navController.navigate("home/purchases/new") },
            onOpenAllPurchases = { navController.navigate("home/purchases") },
            onOpenPurchase = { purchaseId -> navController.navigate(homePurchaseDetailRoute(purchaseId)) },
        )
    }
}

private fun NavGraphBuilder.frontOfficeGraph(navController: NavHostController) {
    composable(FRONT_OFFICE_HOME_ROUTE) {
        FrontOfficeHomeRoute(
            onSwitchToKitchen = { navController.navigateToTopLevel(HOME_ROUTE) },
        )
    }
    composable(FRONT_OFFICE_TABLES_ROUTE) {
        FrontOfficeModuleRoute(
            title = "桌台",
            supporting = "TABLES",
            description = "桌台状态、开台、并台与转台功能将在此工作区独立管理。",
        )
    }
    composable(FRONT_OFFICE_ORDERS_ROUTE) {
        FrontOfficeModuleRoute(
            title = "订单",
            supporting = "ORDERS",
            description = "前厅订单创建、菜品明细与订单状态将在此工作区独立管理。",
        )
    }
    composable(FRONT_OFFICE_SERVICE_ROUTE) {
        FrontOfficeModuleRoute(
            title = "服务",
            supporting = "SERVICE",
            description = "顾客需求、服务提醒与前厅协作将在此工作区独立管理。",
        )
    }
}

private fun NavGraphBuilder.homeTimerGraph(navController: NavHostController) {
    composable(HOME_TIMER_ROUTE) {
        HomeTimerRoute(onBack = { navController.popBackStack() })
    }
}

private const val ALL_PLANS_ROUTE = "home/plans"
private const val PLAN_ADD_ROUTE = "home/plans/add"
private const val PLAN_DETAIL_ROUTE = "home/plans/detail/{planId}"
private const val PLAN_EDIT_ROUTE = "home/plans/edit/{planId}/{kind}"

private fun NavGraphBuilder.planGraph(navController: NavHostController) {
    composable(ALL_PLANS_ROUTE) {
        AllPlansRoute(
            onAdd = { navController.navigate(PLAN_ADD_ROUTE) },
            onOpen = { plan -> navController.navigate(planDetailRoute(plan)) },
        )
    }
    composable(PLAN_ADD_ROUTE) {
        AddPlanRoute(
            onSaved = { navController.popBackStack() },
            onBack = { navController.popBackStack() },
            onOpenRecipeEditor = { recipeId -> navController.navigate(RecipesRoutes.edit(recipeId)) },
        )
    }
    composable(
        route = PLAN_DETAIL_ROUTE,
        arguments = listOf(navArgument("planId") { type = NavType.StringType }),
    ) { entry ->
        PlanDetailRoute(
            planId = entry.arguments?.getString("planId").orEmpty(),
            onBack = { navController.popBackStack() },
            onEdit = { plan -> navController.navigate(planEditRoute(plan)) },
            onDeleted = { navController.popBackStack() },
        )
    }
    composable(
        route = PLAN_EDIT_ROUTE,
        arguments =
            listOf(
                navArgument("planId") { type = NavType.StringType },
                navArgument("kind") { type = NavType.StringType },
            ),
    ) { entry ->
        AddPlanRoute(
            planId = entry.arguments?.getString("planId"),
            kindArg = entry.arguments?.getString("kind"),
            onSaved = { navController.popBackStack() },
            onBack = { navController.popBackStack() },
            onOpenRecipeEditor = { recipeId -> navController.navigate(RecipesRoutes.edit(recipeId)) },
        )
    }
}

/** 首页二级入口的明确占位页；本次不提前实现这些页面。 */
private fun NavGraphBuilder.homePlaceholderGraph(navController: NavHostController) {
    composable("home/purchases/new") {
        PurchaseCreateRoute(
            onBack = { navController.popBackStack() },
            onSaved = { navController.popBackStack() },
        )
    }
    composable("home/purchases") {
        PurchaseListRoute(
            onBack = { navController.popBackStack() },
            onNew = { navController.navigate("home/purchases/new") },
            onOpen = { id -> navController.navigate(homePurchaseDetailRoute(id)) },
        )
    }
    composable(
        route = HOME_PLACEHOLDER_ROUTE,
        arguments =
            listOf(
                navArgument(HOME_PLACEHOLDER_SECTION_ARG) { type = NavType.StringType },
            ),
    ) { entry ->
        val section =
            HomePlaceholderSection.fromRoute(
                entry.arguments?.getString(HOME_PLACEHOLDER_SECTION_ARG),
            ) ?: HomePlaceholderSection.TIMER
        HomePlaceholderRoute(section = section)
    }
    composable(
        route = HOME_PURCHASE_DETAIL_ROUTE,
        arguments =
            listOf(
                navArgument(HOME_PURCHASE_ID_ARG) { type = NavType.StringType },
            ),
    ) { entry ->
        PurchaseDetailRoute(
            id = entry.arguments?.getString(HOME_PURCHASE_ID_ARG).orEmpty(),
            onBack = { navController.popBackStack() },
        )
    }
}

/**
 * 厨房一级页与六个资料库页。
 *
 * `library` 显示厨房首页；`library/{tab}` 的 tab 取六个档案类型。
 * 资料库页共享统一骨架，底栏保持厨房选中；详情/编辑路由由各自能力处理。
 */
private fun NavGraphBuilder.libraryGraph(
    navController: NavHostController,
    onArchiveSortingChanged: (Boolean) -> Unit,
    onArchiveBackLabelChanged: (String) -> Unit,
) {
    composable(LIBRARY_ROUTE) {
        KitchenRoute(
            onOpenCategory = { category ->
                navController.navigate("$LIBRARY_ROUTE/${category.toArchiveSection().routeValue}")
            },
        )
    }
    composable(
        route = LIBRARY_TAB_ROUTE,
        arguments =
            listOf(
                navArgument(LIBRARY_TAB_ARG) { type = NavType.StringType },
            ),
    ) { entry ->
        val section =
            KitchenArchiveSection.fromRoute(entry.arguments?.getString(LIBRARY_TAB_ARG))
                ?: KitchenArchiveSection.SAUCES
        ArchiveLibraryRoute(
            section = section,
            onAdd = { navController.openArchiveAdd(section) },
            onOpenEntry = { archiveEntry -> navController.openArchiveEntry(archiveEntry) },
            onBack = { navController.popBackStack() },
            onBackLabelChanged = onArchiveBackLabelChanged,
            onSortingChanged = onArchiveSortingChanged,
        )
    }
}

private fun NavHostController.openArchiveEntry(entry: KitchenArchiveEntry) {
    when (entry.kind) {
        KitchenArchiveKind.SAUCE -> navigate(SaucesRoutes.detail(entry.id))
        KitchenArchiveKind.INGREDIENT -> navigate(IngredientsRoutes.detail(entry.id))
        KitchenArchiveKind.RECIPE -> navigate(RecipesRoutes.detail(entry.id))
        KitchenArchiveKind.COCKTAIL,
        KitchenArchiveKind.SEASONAL_MENU,
        KitchenArchiveKind.HISTORICAL_MENU,
        -> navigate(kitchenStudioDetailRoute(entry.kind.name, entry.id))
        KitchenArchiveKind.TECHNIQUE,
        KitchenArchiveKind.PRODUCTION_STANDARD,
        KitchenArchiveKind.STORAGE_STANDARD,
        ->
            entry.kind.toReferenceType()?.let { type ->
                navigate(kitchenReferenceDetailRoute(type, entry.id))
            }
    }
}

/** 关联跳转只复用既有详情路由，不引入新的页面层级。 */
private fun NavHostController.openKitchenRelated(
    kind: KitchenRecordKind,
    id: String,
) {
    when (kind) {
        KitchenRecordKind.SAUCE -> navigate(SaucesRoutes.detail(id))
        KitchenRecordKind.INGREDIENT -> navigate(IngredientsRoutes.detail(id))
        KitchenRecordKind.RECIPE -> navigate(RecipesRoutes.detail(id))
        KitchenRecordKind.TECHNIQUE ->
            navigate(kitchenReferenceDetailRoute(KitchenReferenceType.TECHNIQUE, id))

        KitchenRecordKind.PRODUCTION_STANDARD ->
            navigate(kitchenReferenceDetailRoute(KitchenReferenceType.PRODUCTION_STANDARD, id))

        KitchenRecordKind.STORAGE_STANDARD ->
            navigate(kitchenReferenceDetailRoute(KitchenReferenceType.STORAGE_STANDARD, id))
        KitchenRecordKind.COCKTAIL,
        KitchenRecordKind.SEASONAL_MENU,
        KitchenRecordKind.HISTORICAL_MENU,
        -> navigate(kitchenStudioDetailRoute(kind.name, id))
    }
}

private fun NavHostController.openArchiveAdd(section: KitchenArchiveSection) {
    when (section.kind) {
        KitchenArchiveKind.SAUCE -> navigate(SaucesRoutes.edit(null))
        KitchenArchiveKind.INGREDIENT -> navigate(IngredientsRoutes.edit(null))
        KitchenArchiveKind.RECIPE -> navigate(RecipesRoutes.edit(null))
        KitchenArchiveKind.COCKTAIL,
        KitchenArchiveKind.SEASONAL_MENU,
        -> navigate(kitchenStudioNewRoute(section.kind.name))
        KitchenArchiveKind.HISTORICAL_MENU -> Unit
        KitchenArchiveKind.TECHNIQUE,
        KitchenArchiveKind.PRODUCTION_STANDARD,
        KitchenArchiveKind.STORAGE_STANDARD,
        ->
            section.kind.toReferenceType()?.let { type ->
                navigate(kitchenReferenceNewRoute(type))
            }
    }
}

private fun NavGraphBuilder.kitchenReferenceGraph(navController: NavHostController) {
    composable(
        route = KITCHEN_REFERENCE_NEW_ROUTE,
        arguments =
            listOf(
                navArgument(KITCHEN_REFERENCE_KIND_ARG) { type = NavType.StringType },
            ),
    ) {
        KitchenReferenceEditorRoute(onSaved = { navController.popBackStack() })
    }
    composable(
        route = KITCHEN_REFERENCE_DETAIL_ROUTE,
        arguments =
            listOf(
                navArgument(KITCHEN_REFERENCE_KIND_ARG) { type = NavType.StringType },
                navArgument(KITCHEN_REFERENCE_ID_ARG) { type = NavType.StringType },
            ),
    ) { entry ->
        val type = kitchenReferenceTypeFromRoute(entry.arguments?.getString(KITCHEN_REFERENCE_KIND_ARG))
        val id = entry.arguments?.getString(KITCHEN_REFERENCE_ID_ARG).orEmpty()
        KitchenReferenceDetailRoute(
            onEdit = {
                if (type != null) {
                    navController.navigate(kitchenReferenceEditRoute(type, id))
                }
            },
            onArchived = { navController.popBackStack() },
            onOpenRelation = navController::openKitchenRelated,
        )
    }
    composable(
        route = KITCHEN_REFERENCE_EDIT_ROUTE,
        arguments =
            listOf(
                navArgument(KITCHEN_REFERENCE_KIND_ARG) { type = NavType.StringType },
                navArgument(KITCHEN_REFERENCE_ID_ARG) { type = NavType.StringType },
            ),
    ) {
        KitchenReferenceEditorRoute(onSaved = { navController.popBackStack() })
    }
}

private fun NavGraphBuilder.sauceGraph(navController: NavHostController) {
    composable(SaucesRoutes.LIST) {
        SaucesRoute(
            onOpenSauce = { sauceId -> navController.navigate(SaucesRoutes.detail(sauceId)) },
            onAddSauce = { navController.navigate(SaucesRoutes.edit(null)) },
        )
    }
    composable(SaucesRoutes.DETAIL) { entry ->
        val returnedStep by entry.savedStateHandle
            .getStateFlow<Int?>(DETAIL_RETURN_STEP_KEY, null)
            .collectAsStateWithLifecycle()
        SauceDetailRoute(
            onEdit = { sauceId -> navController.navigate(SaucesRoutes.edit(sauceId)) },
            onIssue = { _ ->
                navController.navigate(
                    InventoryRoutes.archiveIssue(sauceId = entry.arguments?.getString(SaucesRoutes.ARG_SAUCE_ID)),
                )
            },
            onOpenRelation = navController::openKitchenRelated,
            onBack = { navController.popBackStack() },
            onStartTimer = { stepNo ->
                val sauceId = entry.arguments?.getString(SaucesRoutes.ARG_SAUCE_ID).orEmpty()
                navController.navigate(CookingRoute.route(CookingSource.SAUCE, sauceId, stepNo))
            },
            scrollToStep = returnedStep,
        )
    }
    composable(SaucesRoutes.EDIT) {
        SauceEditorRoute(
            onSaved = { navController.popBackStack() },
            onCancelled = { navController.popBackStack() },
            onOpenSauce = { sauceId -> navController.navigate(SaucesRoutes.detail(sauceId)) },
            onArchived = { navController.popBackStack() },
        )
    }
}

private fun NavGraphBuilder.ingredientGraph(navController: NavHostController) {
    composable(IngredientsRoutes.LIST) {
        IngredientsRoute(
            onOpenIngredient = { id -> navController.navigate(IngredientsRoutes.detail(id)) },
            onAddIngredient = { navController.navigate(IngredientsRoutes.edit(null)) },
        )
    }
    composable(IngredientsRoutes.DETAIL) {
        IngredientDetailRoute(
            onEdit = { id -> navController.navigate(IngredientsRoutes.edit(id)) },
            onArchived = { navController.popBackStack() },
            onOpenRelation = navController::openKitchenRelated,
            onBack = { navController.popBackStack() },
        )
    }
    composable(IngredientsRoutes.EDIT) {
        IngredientEditorRoute(
            onSaved = { navController.popBackStack() },
            onCancelled = { navController.popBackStack() },
        )
    }
}

private fun NavGraphBuilder.recipeGraph(navController: NavHostController) {
    composable(RecipesRoutes.LIST) {
        RecipesRoute(
            onOpenRecipe = { id -> navController.navigate(RecipesRoutes.detail(id)) },
            onAddRecipe = { navController.navigate(RecipesRoutes.edit(null)) },
        )
    }
    composable(RecipesRoutes.DETAIL) { entry ->
        val returnedStep by entry.savedStateHandle
            .getStateFlow<Int?>(DETAIL_RETURN_STEP_KEY, null)
            .collectAsStateWithLifecycle()
        RecipeDetailRoute(
            onEdit = { id -> navController.navigate(RecipesRoutes.edit(id)) },
            onIssue = { versionId ->
                navController.navigate(InventoryRoutes.archiveIssue(recipeVersionId = versionId))
            },
            onOpenRelation = navController::openKitchenRelated,
            onBack = { navController.popBackStack() },
            onStartTimer = { stepNo ->
                val recipeId = entry.arguments?.getString(RecipesRoutes.ARG_RECIPE_ID).orEmpty()
                navController.navigate(CookingRoute.route(CookingSource.RECIPE, recipeId, stepNo))
            },
            scrollToStep = returnedStep,
        )
    }
    composable(RecipesRoutes.EDIT) {
        RecipeEditorRoute(
            onSaved = { navController.popBackStack() },
            onOpenRelation = navController::openKitchenRelated,
            onArchived = { navController.popBackStack() },
        )
    }
}

/** 统一制作模式：从详情页的步骤进入，退出时把步骤序号带回详情页定位。 */
private fun NavGraphBuilder.cookingGraph(navController: NavHostController) {
    composable(
        route = CookingRoute.ROUTE,
        arguments =
            listOf(
                navArgument(CookingRoute.KIND_ARG) { type = NavType.StringType },
                navArgument(CookingRoute.ID_ARG) { type = NavType.StringType },
                navArgument(CookingRoute.STEP_ARG) { type = NavType.IntType },
            ),
    ) {
        CookingModeRoute(
            onExit = { stepNo ->
                navController.previousBackStackEntry
                    ?.savedStateHandle
                    ?.set(DETAIL_RETURN_STEP_KEY, stepNo)
                navController.popBackStack()
            },
        )
    }
}

private fun NavGraphBuilder.inventoryGraph(
    navController: NavHostController,
    onLocationTopBarActionChanged: (Boolean, () -> Unit) -> Unit,
) {
    composable(InventoryRoutes.EXPIRY_ACTION) {
        ExpiryActionRoute(
            onBack = { navController.popBackStack() },
            onOpenBatch = { batchId -> navController.navigate(InventoryRoutes.batch(batchId)) },
            onProcess = { archiveId, batchId, expired ->
                navController.navigate(
                    InventoryRoutes.issue(
                        archiveId = archiveId,
                        batchId = batchId,
                        note = if (expired) "过期库存报废" else "库存效期处理",
                    ),
                )
            },
        )
    }
    composable(INVENTORY_ROUTE) {
        InventoryHomeRoute(
            onOpenArchive = { archiveId -> navController.navigate(InventoryRoutes.archive(archiveId)) },
            onOpenCategory = { categoryId -> navController.navigate(InventoryRoutes.category(categoryId)) },
            onAddCategory = { navController.navigate(InventoryRoutes.categories()) },
            onOpenPendingStock = { navController.navigate(InventoryRoutes.pendingStock()) },
            onOpenReceipt = { navController.navigate(InventoryRoutes.manualReceipt()) },
            onOpenIssue = { navController.navigate(InventoryRoutes.issue()) },
            onOpenStocktake = { navController.navigate(InventoryRoutes.stocktake()) },
            onOpenLedger = { navController.navigate(InventoryRoutes.ledgerV9()) },
            onOpenManagement = { navController.navigate(InventoryRoutes.management()) },
            onOpenArchives = { navController.navigate(InventoryRoutes.archives()) },
        )
    }
    composable(
        route = InventoryRoutes.CATEGORY,
        arguments = listOf(nullableString(InventoryRoutes.ARG_CATEGORY_ID)),
    ) {
        InventoryCategoryRoute(
            onOpenCategory = { categoryId -> navController.navigate(InventoryRoutes.category(categoryId)) },
            onOpenArchive = { archiveId -> navController.navigate(InventoryRoutes.archive(archiveId)) },
            onNewArchive = { navController.navigate(InventoryRoutes.archiveNew()) },
            onManage = { navController.navigate(InventoryRoutes.categories()) },
            onBack = { navController.popBackStack() },
        )
    }
    composable(InventoryRoutes.CATEGORY_MANAGE) {
        CategoryManageRoute(onBack = { navController.popBackStack() })
    }
    composable(
        route = InventoryRoutes.ARCHIVES,
        arguments = listOf(nullableString(InventoryRoutes.ARG_FILTER)),
    ) {
        ArchiveListRoute(
            onOpenArchive = { archiveId -> navController.navigate(InventoryRoutes.archive(archiveId)) },
            onNewArchive = { navController.navigate(InventoryRoutes.archiveNew()) },
        )
    }
    composable(InventoryRoutes.ARCHIVE) {
        ArchiveDetailRoute(
            onOpenBatch = { batchId -> navController.navigate(InventoryRoutes.batch(batchId)) },
            onOpenBatches = { archiveId -> navController.navigate(InventoryRoutes.batches(archiveId)) },
            onEdit = { archiveId -> navController.navigate(InventoryRoutes.archiveEdit(archiveId)) },
            onBack = { navController.popBackStack() },
            onReceipt = { archiveId -> navController.navigate(InventoryRoutes.receipt(archiveId)) },
            onIssue = { archiveId -> navController.navigate(InventoryRoutes.issue(archiveId)) },
            onStocktake = { archiveId ->
                navController.navigate(InventoryRoutes.stocktake(scope = "ARCHIVE", scopeRef = archiveId))
            },
            onScanBarcode = { currentBarcode ->
                navController.currentBackStackEntry?.savedStateHandle?.set("archive_barcode_current", currentBarcode)
                navController.navigate(ARCHIVE_BARCODE_SCAN_ROUTE)
            },
            onDeleted = { navController.popBackStack() },
        )
    }
    composable(
        route = InventoryRoutes.ARCHIVE_EDIT,
        arguments =
            listOf(
                nullableString(InventoryRoutes.ARG_ARCHIVE_ID),
                nullableString(InventoryRoutes.ARG_KIND),
                nullableString(InventoryRoutes.ARG_SAUCE_ID),
                nullableString(InventoryRoutes.ARG_NAME),
                nullableString(InventoryRoutes.ARG_BARCODE),
            ),
    ) { entry ->
        val scannedBarcode = entry.arguments?.getString(InventoryRoutes.ARG_BARCODE).orEmpty()
        ArchiveEditRoute(
            onSaved = { archiveId ->
                if (scannedBarcode.isNotBlank()) {
                    navController.navigate(InventoryRoutes.pendingStock()) {
                        popUpTo(SCAN_ROUTE) { inclusive = false }
                    }
                } else if (navController.previousBackStackEntry?.destination?.route == InventoryRoutes.ARCHIVE) {
                    // 编辑已有档案：直接关闭编辑页，复用原详情页，避免重复压入档案详情。
                    navController.popBackStack()
                } else {
                    // 新建档案：只移除编辑页，保留打开编辑器前的分类/列表页面。
                    navController.navigate(InventoryRoutes.archive(archiveId)) {
                        popUpTo(InventoryRoutes.ARCHIVE_EDIT) { inclusive = true }
                    }
                }
            },
            onBack = { navController.popBackStack() },
            onScanBarcode = { navController.navigate(ARCHIVE_BARCODE_SCAN_ROUTE) },
        )
    }
    composable(InventoryRoutes.BATCHES) {
        BatchListRoute(onOpenBatch = { batchId -> navController.navigate(InventoryRoutes.batch(batchId)) })
    }
    composable(InventoryRoutes.BATCH_HISTORY) {
        BatchHistoryRoute(
            onOpenBatch = { batchId -> navController.navigate(InventoryRoutes.batch(batchId)) },
        )
    }
    composable(InventoryRoutes.BATCH) {
        BatchDetailRoute(
            onTransfer = { navController.navigate(InventoryRoutes.locations()) },
            onPrintLabel = { batchId ->
                navController.navigate(
                    InventoryRoutes.printPreview("LABEL", batchId, 70),
                )
            },
            onPrintBarcode = { batchId ->
                val route = InventoryRoutes.printPreview("BATCH_CODE", batchId, 50)
                navController.navigate(route)
            },
        )
    }
    composable(InventoryRoutes.PENDING_STOCK) {
        PendingStockRoute(
            onBack = { navController.popBackStack() },
            onCompleted = { navController.popBackStack() },
        )
    }
    composable(InventoryRoutes.MANUAL_RECEIPT) {
        ReceiptRoute(
            onBack = { navController.popBackStack() },
            onPrint = { kind, refId -> navController.navigate(InventoryRoutes.printPreview(kind, refId, 80)) },
            onSaved = { navController.popBackStack() },
            isPurchase = false,
            onOpenManual = { navController.replaceReceiptMode(InventoryRoutes.manualReceipt()) },
            onOpenPurchase = { navController.replaceReceiptMode(InventoryRoutes.purchase()) },
        )
    }
    composable(
        route = InventoryRoutes.RECEIPT,
        arguments = listOf(nullableString(InventoryRoutes.ARG_ARCHIVE_ID)),
    ) {
        ReceiptRoute(
            onBack = { navController.popBackStack() },
            onPrint = { kind, refId -> navController.navigate(InventoryRoutes.printPreview(kind, refId, 80)) },
            onSaved = { navController.popBackStack() },
            isPurchase = false,
            onOpenManual = { navController.replaceReceiptMode(InventoryRoutes.manualReceipt()) },
            onOpenPurchase = { navController.replaceReceiptMode(InventoryRoutes.purchase()) },
        )
    }
    composable(InventoryRoutes.PURCHASE) {
        ReceiptRoute(
            onBack = { navController.popBackStack() },
            onPrint = { kind, refId -> navController.navigate(InventoryRoutes.printPreview(kind, refId, 80)) },
            onSaved = { navController.popBackStack() },
            isPurchase = true,
            onOpenManual = { navController.replaceReceiptMode(InventoryRoutes.manualReceipt()) },
            onOpenPurchase = { navController.replaceReceiptMode(InventoryRoutes.purchase()) },
        )
    }
    composable(
        route = InventoryRoutes.ISSUE,
        arguments =
            listOf(
                nullableString(InventoryRoutes.ARG_ARCHIVE_ID),
                nullableString(InventoryRoutes.ARG_RECIPE_VERSION_ID),
                nullableString(InventoryRoutes.ARG_SAUCE_ID),
                nullableString(InventoryRoutes.ARG_BATCH_ID),
                nullableString(InventoryRoutes.ARG_NOTE),
            ),
    ) {
        IssueRoute(
            onBack = { navController.popBackStack() },
            onPrint = { kind, refId -> navController.navigate(InventoryRoutes.printPreview(kind, refId, 80)) },
        )
    }
    dialog(
        route = InventoryRoutes.ARCHIVE_ISSUE,
        arguments =
            listOf(
                nullableString(InventoryRoutes.ARG_ARCHIVE_ID),
                nullableString(InventoryRoutes.ARG_RECIPE_VERSION_ID),
                nullableString(InventoryRoutes.ARG_SAUCE_ID),
            ),
        dialogProperties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        IssueRoute(
            onBack = { navController.popBackStack() },
            onPrint = { kind, refId -> navController.navigate(InventoryRoutes.printPreview(kind, refId, 80)) },
            modifier = Modifier.fillMaxSize(),
        )
    }
    composable(
        route = InventoryRoutes.STOCKTAKE,
        arguments =
            listOf(
                nullableString(InventoryRoutes.ARG_SCOPE),
                nullableString(InventoryRoutes.ARG_SCOPE_REF),
            ),
    ) {
        StocktakeRoute(onBack = { navController.popBackStack() })
    }
    composable(InventoryRoutes.FREEZE) {
        FreezeRoute(
            onBack = { navController.popBackStack() },
            onOpenBatch = { batchId -> navController.navigate(InventoryRoutes.batch(batchId)) },
        )
    }
    composable(InventoryRoutes.TEMPORARY) {
        TemporaryRoute(onBack = { navController.popBackStack() })
    }
    composable(InventoryRoutes.BARCODE_POOL) {
        BarcodePoolRoute(onBack = { navController.popBackStack() })
    }
    composable(InventoryRoutes.LOCATIONS) {
        LocationRoute(
            onBack = { navController.popBackStack() },
            onTopBarActionChanged = onLocationTopBarActionChanged,
        )
    }
    composable(InventoryRoutes.LEDGER_V9) {
        LedgerV9Route(onBack = { navController.popBackStack() })
    }
    composable(InventoryRoutes.RECYCLE) {
        RecycleRoute(onBack = { navController.popBackStack() })
    }
    composable(InventoryRoutes.RULES) {
        RulesRoute(onBack = { navController.popBackStack() })
    }
    composable(InventoryRoutes.MANAGEMENT) {
        InventoryManagementRoute(
            onBack = { navController.popBackStack() },
            onCategories = { navController.navigate(InventoryRoutes.categories()) },
            onLocations = { navController.navigate(InventoryRoutes.locations()) },
            onRecycle = { navController.navigate(InventoryRoutes.recycle()) },
            onLedger = { navController.navigate(InventoryRoutes.ledgerV9()) },
            onFreeze = { navController.navigate(InventoryRoutes.freeze()) },
            onTemporary = { navController.navigate(InventoryRoutes.temporary()) },
            onBarcodePool = { navController.navigate(InventoryRoutes.barcodePool()) },
            onRules = { navController.navigate(InventoryRoutes.rules()) },
        )
    }
    composable(
        route = InventoryRoutes.PRINT_PREVIEW,
        arguments =
            listOf(
                navArgument(InventoryRoutes.ARG_PRINT_KIND) { type = NavType.StringType },
                navArgument(InventoryRoutes.ARG_REF_ID) { type = NavType.StringType },
                nullableString(InventoryRoutes.ARG_WIDTH),
            ),
    ) {
        PrintPreviewRoute(
            onBack = { navController.popBackStack() },
            onPrinted = { navController.popBackStack() },
        )
    }
    // 旧入口继续保留：商品维度详情、旧流水、旧出入库表单与需求计划。
    composable(InventoryRoutes.PRODUCT) {
        InventoryDetailRoute(
            onIssueBatch = { batchId -> navController.navigate(InventoryRoutes.issueLegacy(batchId)) },
            onAdjustBatch = { batchId -> navController.navigate(InventoryRoutes.adjustLegacy(batchId)) },
        )
    }
    composable(InventoryRoutes.LEDGER) {
        InventoryLedgerRoute()
    }
    composable(InventoryRoutes.MOVEMENT) {
        StockMovementRoute(onSaved = { navController.popBackStack() })
    }
    composable(InventoryRoutes.PLAN) {
        RequirementPlanRoute()
    }
}

/** 手动/采购入库属于同一页面的模式切换，不把另一个模式压入返回栈。 */
private fun NavHostController.replaceReceiptMode(targetRoute: String) {
    val current = currentBackStackEntry ?: return
    if (current.destination.route == targetRoute) return
    navigate(targetRoute) {
        popUpTo(current.destination.id) { inclusive = true }
        launchSingleTop = true
    }
}

/** 可空字符串路由参数；扫码交接与筛选都会用到。 */
private fun nullableString(name: String): NamedNavArgument =
    navArgument(name) {
        type = NavType.StringType
        nullable = true
        defaultValue = null
    }

/**
 * 扫码入口：已有库存档案由扫码页顶部短暂提示；未建档物品直接进入新建库存档案。
 */
private fun NavGraphBuilder.scanGraph(navController: NavHostController) {
    dialog(ARCHIVE_BARCODE_SCAN_ROUTE) {
        val archiveEntry = navController.getBackStackEntry(InventoryRoutes.ARCHIVE)
        val archiveViewModel: ArchiveDetailViewModel = hiltViewModel(archiveEntry)
        ArchiveBarcodeScanRoute(
            oldBarcode = archiveEntry.savedStateHandle.get<String>("archive_barcode_current"),
            onConfirm = { barcode, onComplete ->
                archiveViewModel.replaceBarcodeFromScanner(barcode) { saved ->
                    onComplete(saved)
                    if (saved) navController.popBackStack()
                }
            },
            onBack = { navController.popBackStack() },
        )
    }
    composable(SCAN_ROUTE) {
        ScanRoute(
            onCapture = { capture ->
                navController.navigate(InventoryRoutes.archiveNew(barcode = capture.rawValue))
            },
            onOpenArchive = { archiveId ->
                navController.navigate(InventoryRoutes.archive(archiveId))
            },
            onOpenBatch = { batchId ->
                navController.navigate(InventoryRoutes.batch(batchId))
            },
            onBack = { navController.backOrStart(APP_START_ROUTE) },
        )
    }
}

private const val ARCHIVE_BARCODE_SCAN_ROUTE = "inventory/archive-barcode-scan"
private const val UNIT_MANAGEMENT_ROUTE = "settings/units"
private const val PLAN_RECYCLE_BIN_ROUTE = "settings/plan-recycle-bin"

private const val CHAT_ROUTE = "settings/chat"
private const val CHAT_DETAIL_ROUTE = "settings/chat/{conversationId}"
private const val SCHEDULE_MANAGEMENT_ROUTE = "settings/schedule-management"

private fun NavGraphBuilder.settingsGraph(navController: NavHostController) {
    composable(IdentityRoutes.NOTIFICATIONS) {
        WorkNotificationsRoute(onBack = { navController.popBackStack() })
    }
    composable(IdentityRoutes.TASKS) {
        PendingTasksRoute(onBack = { navController.popBackStack() })
    }
    composable(IdentityRoutes.LEAVE_SHIFT_APPROVALS) {
        LeaveShiftApprovalRoute(onBack = { navController.popBackStack() })
    }
    composable(IdentityRoutes.PROFILE) {
        IdentityProfileRoute(onBack = { navController.popBackStack() })
    }
    composable(IdentityRoutes.ORGANIZATION) {
        IdentityOrganizationRoute(onBack = { navController.popBackStack() })
    }
    composable(IdentityRoutes.EMPLOYEES) {
        IdentityEmployeesRoute(onBack = { navController.popBackStack() })
    }
    composable(IdentityRoutes.ROLES) {
        IdentityRolesRoute(onBack = { navController.popBackStack() })
    }
    composable(IdentityRoutes.WORKSPACE) {
        IdentityWorkspaceRoute(onBack = { navController.popBackStack() })
    }
    composable(IdentityRoutes.CONTACTS) {
        IdentityContactsRoute(onBack = { navController.popBackStack() })
    }
    composable(SETTINGS_ROUTE) {
        SettingsRoute(
            onOpenUnits = { navController.navigate(UNIT_MANAGEMENT_ROUTE) },
            onOpenBatchHistory = { navController.navigate(InventoryRoutes.batchHistory()) },
            onOpenInventoryLedger = { navController.navigate(InventoryRoutes.ledgerV9()) },
            onOpenPlanRecycleBin = { navController.navigate(PLAN_RECYCLE_BIN_ROUTE) },
            onOpenChat = { navController.navigate(CHAT_ROUTE) },
            onOpenProfile = { navController.navigate(IdentityRoutes.PROFILE) },
            onOpenOrganization = { navController.navigate(IdentityRoutes.ORGANIZATION) },
            onOpenEmployees = { navController.navigate(IdentityRoutes.EMPLOYEES) },
            onOpenRoles = { navController.navigate(IdentityRoutes.ROLES) },
            onOpenWorkspace = { navController.navigate(IdentityRoutes.WORKSPACE) },
            onOpenContacts = { navController.navigate(IdentityRoutes.CONTACTS) },
            onOpenNotifications = { navController.navigate(IdentityRoutes.NOTIFICATIONS) },
            onOpenTasks = { navController.navigate(IdentityRoutes.TASKS) },
            onOpenLeaveShiftApprovals = { navController.navigate(IdentityRoutes.LEAVE_SHIFT_APPROVALS) },
            onOpenScheduleManagement = { navController.navigate(SCHEDULE_MANAGEMENT_ROUTE) },
        )
    }
    composable(SCHEDULE_MANAGEMENT_ROUTE) {
        ScheduleManagementRoute(onBack = { navController.popBackStack() })
    }
    composable(CHAT_ROUTE) {
        ChatRoute(
            onOpenConversation = { conversationId ->
                navController.navigate("settings/chat/$conversationId")
            },
        )
    }
    composable(
        route = CHAT_DETAIL_ROUTE,
        arguments = listOf(navArgument("conversationId") { type = NavType.StringType }),
    ) {
        ChatDetailRoute()
    }
    composable(UNIT_MANAGEMENT_ROUTE) {
        UnitManagementRoute()
    }
    composable(PLAN_RECYCLE_BIN_ROUTE) {
        PlanRecycleBinRoute(onBack = { navController.popBackStack() })
    }
}

/** 一级入口没有可返回的页面时回到首页，避免"返回"变成无响应。 */
private fun NavHostController.backOrStart(startRoute: String) {
    if (!popBackStack()) {
        navigate(startRoute) { launchSingleTop = true }
    }
}

/**
 * 从任意页面进入五项一级入口。
 *
 * 一级入口必须可确定地打开自己的根页；这里不保存/恢复子页面状态，
 * 避免厨房根页与 `library/{tab}` 共用路由时被错误还原为上次的 Tab。
 */
private fun NavHostController.navigateToTopLevel(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = false }
        launchSingleTop = true
        restoreState = false
    }
}

/** 品牌标识返回首页；已在首页时只做 singleTop，不新建副本。 */
private fun NavHostController.openHome() {
    navigate(HOME_ROUTE) {
        popUpTo(HOME_ROUTE) { inclusive = false }
        launchSingleTop = true
    }
}

/**
 * 恢复的系统任务可能停在业务页；新进程第一次进入时回到首页。
 *
 * 同一进程内的配置变更不触发，因为 [NavigationProcessState] 已标记启动。
 */
private fun NavHostController.resetToHomeIfRestored() {
    if (currentDestination?.route == HOME_ROUTE) return
    if (popBackStack(HOME_ROUTE, inclusive = false)) return
    navigate(HOME_ROUTE) {
        popUpTo(0) { inclusive = true }
        launchSingleTop = true
    }
}

/** 进程级一次性标记；进程被杀后自然重置。 */

/** 制作模式返回详情页时携带的原始步骤序号（1 起）。 */
private const val DETAIL_RETURN_STEP_KEY: String = "detailReturnStep"

private object NavigationProcessState {
    private var started = false

    fun markStarted(): Boolean {
        if (started) return false
        started = true
        return true
    }
}

private fun NavGraphBuilder.kitchenStudioGraph(navController: NavHostController) {
    composable(
        route = KITCHEN_STUDIO_NEW_ROUTE,
        arguments = listOf(navArgument(KITCHEN_STUDIO_KIND_ARG) { type = NavType.StringType }),
    ) { entry ->
        KitchenStudioRecordRoute(
            kind = entry.arguments?.getString(KITCHEN_STUDIO_KIND_ARG).orEmpty(),
            id = null,
            editable = true,
            onBack = { navController.popBackStack() },
            onEdit = {},
            onDuplicate = {},
        )
    }
    composable(
        route = KITCHEN_STUDIO_DETAIL_ROUTE,
        arguments =
            listOf(
                navArgument(KITCHEN_STUDIO_KIND_ARG) { type = NavType.StringType },
                navArgument(KITCHEN_STUDIO_ID_ARG) { type = NavType.StringType },
            ),
    ) { entry ->
        val kind = entry.arguments?.getString(KITCHEN_STUDIO_KIND_ARG).orEmpty()
        val id = entry.arguments?.getString(KITCHEN_STUDIO_ID_ARG).orEmpty()
        KitchenStudioRecordRoute(
            kind = kind,
            id = id,
            editable = false,
            onBack = { navController.popBackStack() },
            onEdit = { navController.navigate(kitchenStudioEditRoute(kind, id)) },
            onDuplicate = { newId -> navController.navigate(kitchenStudioEditRoute("SEASONAL_MENU", newId)) },
        )
    }
    composable(
        route = KITCHEN_STUDIO_EDIT_ROUTE,
        arguments =
            listOf(
                navArgument(KITCHEN_STUDIO_KIND_ARG) { type = NavType.StringType },
                navArgument(KITCHEN_STUDIO_ID_ARG) { type = NavType.StringType },
            ),
    ) { entry ->
        KitchenStudioRecordRoute(
            kind = entry.arguments?.getString(KITCHEN_STUDIO_KIND_ARG).orEmpty(),
            id = entry.arguments?.getString(KITCHEN_STUDIO_ID_ARG).orEmpty(),
            editable = true,
            onBack = { navController.popBackStack() },
            onEdit = {},
            onDuplicate = {},
        )
    }
}

package com.example.jansaarthi.ui.navigation

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import com.example.jansaarthi.App
import com.example.jansaarthi.ui.components.AppBottomNavigation
import com.example.jansaarthi.ui.screens.splash.SplashScreen
import com.example.jansaarthi.ui.screens.onboarding.OnboardingScreen
import com.example.jansaarthi.ui.screens.home.HomeScreen
import com.example.jansaarthi.ui.screens.schemes.SchemeDetailsScreen
import com.example.jansaarthi.ui.screens.schemes.SchemesScreen
import com.example.jansaarthi.ui.screens.calculator.CalculatorScreen
import com.example.jansaarthi.ui.screens.partners.PartnersScreen
import com.example.jansaarthi.ui.screens.profile.*
import com.example.jansaarthi.ui.screens.notifications.NotificationScreen
import com.example.jansaarthi.ui.screens.rag.RagScreen
import com.example.jansaarthi.ui.screens.recommendations.RecommendationsScreen
import com.example.jansaarthi.ui.screens.requirement.RequirementScreen
import com.example.jansaarthi.ui.screens.saved.SavedSchemesScreen
import com.example.jansaarthi.ui.screens.comparison.SchemeComparisonScreen
import com.example.jansaarthi.ui.screens.clarification.ClarificationScreen

object Routes {
    const val SPLASH = "splash"
    const val ONBOARDING = "onboarding"
    
    // Auth Routes
    const val LOGIN = "login"
    const val REGISTER = "register"
    const val FORGOT_PASSWORD = "forgot_password"
    
    // Bottom Nav Routes
    const val HOME = "home"
    const val SCHEMES = "schemes"
    const val CALCULATOR = "calculator"
    const val PARTNERS = "partners"
    const val PROFILE = "profile"
    
    // Profile Sub-Routes
    const val PROFILE_KYC = "profile_kyc"
    const val PROFILE_BASIC = "profile_basic"
    const val PROFILE_CATEGORY_INCOME = "profile_category_income"
    const val PROFILE_BUSINESS_CREDIT = "profile_business_credit"
    const val PROFILE_IDENTITY_VERIFICATION = "profile_identity_verification"
    const val PROFILE_BUSINESS = "profile_business"
    const val PROFILE_CATEGORY = "profile_category"
    const val PROFILE_LANGUAGE = "profile_language"
    const val PROFILE_NOTIFICATIONS = "profile_notifications"
    const val PROFILE_SUPPORT = "profile_support"
    
    // Feature Routes
    const val REQUIREMENT = "requirement"
    const val CLARIFY = "clarify"
    const val RAG_QUERY = "rag_query"
    const val SCHEME_DETAILS = "scheme_details"
    const val SCHEME_DETAILS_ARG = "schemeId"
    const val SCHEME_DETAILS_WITH_ARG = "scheme_details/{schemeId}"
    const val RECOMMENDATIONS = "recommendations"
    const val SAVED_SCHEMES = "saved_schemes"
    const val SCHEME_COMPARISON = "scheme_comparison"
    const val ELIGIBILITY = "eligibility"
    const val PARTNER_DETAILS = "partner_details"
    const val DOCUMENTS = "documents"
    const val ACTION_PLAN = "action_plan"

    fun schemeDetailsRoute(schemeId: String): String {
        val clean = schemeId.trim()
        val encoded = try {
            java.net.URLEncoder.encode(clean, "UTF-8").replace("+", "%20")
        } catch (_: Exception) {
            clean
        }
        return "$SCHEME_DETAILS/$encoded"
    }
}

@Composable
fun AppNavGraph(
    navController: NavHostController,
    startDestination: String = Routes.SPLASH
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val isLoggedIn = App.instance.authRepository.isLoggedIn()
    val bottomBarRoutes = listOf(
        Routes.HOME, Routes.SCHEMES, Routes.CALCULATOR, Routes.PARTNERS
    )
    val showBottomBar = isLoggedIn && (currentRoute in bottomBarRoutes)

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                AppBottomNavigation(navController = navController, currentRoute = currentRoute ?: Routes.HOME)
            }
        }
    ) { paddingValues ->
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier.padding(paddingValues)
        ) {
            composable(Routes.SPLASH) {
                SplashScreen(
                    onNavigateToOnboarding = {
                        navController.navigate(Routes.ONBOARDING) {
                            popUpTo(Routes.SPLASH) { inclusive = true }
                        }
                    },
                    onNavigateToHome = {
                        val authStatus = App.instance.authRepository.isLoggedIn()
                        navController.navigate(if (authStatus) Routes.HOME else Routes.LOGIN) {
                            popUpTo(Routes.SPLASH) { inclusive = true }
                        }
                    }
                )
            }
            
            composable(Routes.ONBOARDING) {
                OnboardingScreen(
                    onFinish = {
                        navController.navigate(Routes.LOGIN) {
                            popUpTo(Routes.ONBOARDING) { inclusive = true }
                        }
                    }
                )
            }

            composable(Routes.LOGIN) {
                com.example.jansaarthi.ui.screens.auth.LoginScreen(
                    onNavigateToHome = {
                        navController.navigate(Routes.HOME) {
                            popUpTo(Routes.LOGIN) { inclusive = true }
                        }
                    },
                    onNavigateToRegister = {
                        navController.navigate(Routes.REGISTER)
                    },
                    onNavigateToForgotPassword = {
                        navController.navigate(Routes.FORGOT_PASSWORD)
                    }
                )
            }

            composable(Routes.FORGOT_PASSWORD) {
                com.example.jansaarthi.ui.screens.auth.ForgotPasswordScreen(
                    onNavigateBack = {
                        navController.popBackStack()
                    },
                    onNavigateToLogin = {
                        navController.navigate(Routes.LOGIN) {
                            popUpTo(Routes.FORGOT_PASSWORD) { inclusive = true }
                        }
                    }
                )
            }

            composable(Routes.REGISTER) {
                com.example.jansaarthi.ui.screens.auth.RegisterScreen(
                    onNavigateToLogin = {
                        navController.popBackStack()
                    },
                    onNavigateToHome = {
                        navController.navigate(Routes.HOME) {
                            popUpTo(Routes.LOGIN) { inclusive = true }
                        }
                    }
                )
            }
            
            composable(Routes.HOME) {
                AuthGuard(navController) { HomeScreen(navController) }
            }
            composable(Routes.SCHEMES) {
                AuthGuard(navController) { SchemesScreen(navController) }
            }
            composable(Routes.CALCULATOR) {
                AuthGuard(navController) { CalculatorScreen(navController) }
            }
            composable(Routes.PARTNERS) {
                AuthGuard(navController) { PartnersScreen(navController) }
            }
            composable(Routes.PROFILE) {
                AuthGuard(navController) { ProfileScreen(navController) }
            }
            composable(Routes.PROFILE_BASIC) {
                AuthGuard(navController) { BasicDetailsScreen(navController) }
            }
            composable(Routes.PROFILE_CATEGORY_INCOME) {
                AuthGuard(navController) { CategoryIncomeScreen(navController) }
            }
            composable(Routes.PROFILE_BUSINESS_CREDIT) {
                AuthGuard(navController) { BusinessCreditScreen(navController) }
            }
            composable(Routes.PROFILE_IDENTITY_VERIFICATION) {
                AuthGuard(navController) { IdentityVerificationScreen(navController) }
            }
            composable(Routes.PROFILE_NOTIFICATIONS) {
                AuthGuard(navController) { NotificationScreen(navController) }
            }
            composable(Routes.PROFILE_SUPPORT) {
                AuthGuard(navController) { com.example.jansaarthi.ui.screens.PlaceholderScreen(navController, "Help & Support") }
            }
                                                                        
            composable(Routes.REQUIREMENT) {
                AuthGuard(navController) {
                    RequirementScreen(
                        onBack = { navController.popBackStack() },
                        onContinue = { navController.navigate(Routes.CLARIFY) },
                        onUseSavedProfile = { navController.navigate(Routes.RECOMMENDATIONS) },
                        onAskAiClick = { navController.navigate(Routes.RAG_QUERY) }
                    )
                }
            }

            composable(Routes.CLARIFY) {
                AuthGuard(navController) {
                    ClarificationScreen(
                        onBackExit = { navController.popBackStack() },
                        onNavigateToRecommendations = {
                            navController.navigate(Routes.RECOMMENDATIONS) {
                                popUpTo(Routes.CLARIFY) { inclusive = true }
                            }
                        },
                        onRequireLogin = {
                            App.instance.savedSchemeRepository.clearLocalState()
                            App.instance.comparisonRepository.clearAll()
                            App.instance.recommendationRepository.clearClarificationSession()
                            App.instance.recommendationRepository.clearPendingRequest()
                            App.instance.authRepository.logout()
                            navController.navigate(Routes.LOGIN) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    )
                }
            }

            composable(Routes.RAG_QUERY) {
                AuthGuard(navController) {
                    RagScreen(
                        onBack = { navController.popBackStack() },
                        onNavigateToScheme = { schemeId ->
                            if (schemeId.isNotBlank()) {
                                navController.navigate(Routes.schemeDetailsRoute(schemeId))
                            }
                        }
                    )
                }
            }

            composable(
                route = Routes.SCHEME_DETAILS_WITH_ARG,
                arguments = listOf(
                    navArgument(Routes.SCHEME_DETAILS_ARG) {
                        type = NavType.StringType
                    }
                )
            ) { backStackEntry ->
                val schemeId = backStackEntry.arguments?.getString(Routes.SCHEME_DETAILS_ARG).orEmpty()
                AuthGuard(navController) {
                    SchemeDetailsScreen(
                        schemeId = schemeId,
                        onBack = { navController.popBackStack() },
                        onOpenComparison = { navController.navigate(Routes.SCHEME_COMPARISON) }
                    )
                }
            }

            composable(Routes.SCHEME_DETAILS) {
                AuthGuard(navController) {
                    SchemeDetailsScreen(
                        schemeId = "",
                        onBack = { navController.popBackStack() },
                        onOpenComparison = { navController.navigate(Routes.SCHEME_COMPARISON) }
                    )
                }
            }
            composable(Routes.RECOMMENDATIONS) {
                AuthGuard(navController) {
                    RecommendationsScreen(
                        onBack = { navController.popBackStack() },
                        onEditRequirement = {
                            if (!navController.popBackStack(Routes.REQUIREMENT, inclusive = false)) {
                                navController.navigate(Routes.REQUIREMENT) {
                                    launchSingleTop = true
                                }
                            }
                        },
                        onNavigateToProfile = { navController.navigate(Routes.PROFILE) },
                        onViewSchemeDetails = { schemeId ->
                            if (schemeId.isNotBlank()) {
                                navController.navigate(Routes.schemeDetailsRoute(schemeId))
                            }
                        },
                        onOpenComparison = {
                            navController.navigate(Routes.SCHEME_COMPARISON)
                        },
                        onEditClarificationAnswers = { sid ->
                            App.instance.recommendationRepository.setEditClarificationSessionId(sid)
                            navController.navigate(Routes.CLARIFY) {
                                popUpTo(Routes.RECOMMENDATIONS) { inclusive = true }
                            }
                        },
                        onRequireLogin = {
                            App.instance.savedSchemeRepository.clearLocalState()
                            App.instance.comparisonRepository.clearAll()
                            App.instance.recommendationRepository.clearClarificationSession()
                            App.instance.recommendationRepository.clearPendingRequest()
                            App.instance.authRepository.logout()
                            navController.navigate(Routes.LOGIN) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    )
                }
            }
            composable(Routes.SAVED_SCHEMES) {
                AuthGuard(navController) {
                    SavedSchemesScreen(
                        onBack = { navController.popBackStack() },
                        onExploreCatalogue = {
                            navController.navigate(Routes.SCHEMES) {
                                popUpTo(Routes.HOME) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onViewSchemeDetails = { schemeId ->
                            if (schemeId.isNotBlank()) {
                                navController.navigate(Routes.schemeDetailsRoute(schemeId))
                            }
                        },
                        onOpenComparison = {
                            navController.navigate(Routes.SCHEME_COMPARISON)
                        },
                        onRequireLogin = {
                            App.instance.savedSchemeRepository.clearLocalState()
                            App.instance.comparisonRepository.clearAll()
                            App.instance.recommendationRepository.clearClarificationSession()
                            App.instance.recommendationRepository.clearPendingRequest()
                            App.instance.authRepository.logout()
                            navController.navigate(Routes.LOGIN) {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    )
                }
            }
            composable(Routes.SCHEME_COMPARISON) {
                AuthGuard(navController) {
                    SchemeComparisonScreen(
                        onBack = { navController.popBackStack() },
                        onBrowseCatalogue = {
                            navController.navigate(Routes.SCHEMES) {
                                popUpTo(Routes.HOME) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onViewSchemeDetails = { schemeId ->
                            if (schemeId.isNotBlank()) {
                                navController.navigate(Routes.schemeDetailsRoute(schemeId))
                            }
                        }
                    )
                }
            }
            composable(Routes.ELIGIBILITY) {
                AuthGuard(navController) { com.example.jansaarthi.ui.screens.PlaceholderScreen(navController, "Eligibility", Routes.CALCULATOR) }
            }
            composable(Routes.PARTNER_DETAILS) {
                AuthGuard(navController) { com.example.jansaarthi.ui.screens.PlaceholderScreen(navController, "Partner Details", Routes.DOCUMENTS) }
            }
            composable(Routes.DOCUMENTS) {
                AuthGuard(navController) { com.example.jansaarthi.ui.screens.PlaceholderScreen(navController, "Documents", Routes.ACTION_PLAN) }
            }
            composable(Routes.ACTION_PLAN) {
                AuthGuard(navController) { com.example.jansaarthi.ui.screens.PlaceholderScreen(navController, "Action Plan", Routes.HOME) }
            }
        }
    }
}

/**
 * Navigation guard ensuring unauthenticated users cannot access protected screens.
 * If user is not authenticated, redirects directly to Login and clears backstack.
 */
@Composable
private fun AuthGuard(
    navController: NavHostController,
    content: @Composable () -> Unit
) {
    val isLoggedIn = App.instance.authRepository.isLoggedIn()
    if (!isLoggedIn) {
        LaunchedEffect(Unit) {
            navController.navigate(Routes.LOGIN) {
                popUpTo(0) { inclusive = true }
            }
        }
    } else {
        content()
    }
}

package com.example.ui.privacy

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FrontHand
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController

@Composable
fun AuthorizedWebsitesScreen(navController: NavController) {
    val context = LocalContext.current
    val state by PrivacySettingsManager.state.collectAsStateWithLifecycle()
    val websites = state.authorizedWebsites

    var siteToDisconnect by remember { mutableStateOf<AuthorizedWebsite?>(null) }
    var showDisconnectAllDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PrivacyColors.ScreenBackground)
    ) {
        PrivacyTopBar(
            title = "Авторизованные сайты",
            onBack = { navController.popBackStack() },
            backTestTag = "authorized_websites_back_button"
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
        ) {
            Spacer(modifier = Modifier.height(6.dp))

            if (websites.isNotEmpty()) {
                PrivacyCard {
                    PrivacyValueRow(
                        title = "Отключить все сайты",
                        titleColor = PrivacyColors.DestructiveRed,
                        leadingIcon = Icons.Outlined.FrontHand,
                        leadingIconTint = PrivacyColors.DestructiveRed,
                        testTag = "authorized_websites_disconnect_all",
                        onClick = { showDisconnectAllDialog = true }
                    )
                }

                PrivacyFooterText(
                    text = "Вы можете использовать свой аккаунт для авторизации на сайтах, которые поддерживают вход через KuoteX."
                )

                Spacer(modifier = Modifier.height(6.dp))

                PrivacyCard(header = "Подключённые сайты") {
                    websites.forEachIndexed { idx, site ->
                        if (idx > 0) PrivacyCardDivider()
                        AuthorizedWebsiteRow(
                            site = site,
                            onClick = { siteToDisconnect = site }
                        )
                    }
                }

                PrivacyFooterText(
                    text = "Нажмите на сайт, чтобы отключить его."
                )
            } else {
                Spacer(modifier = Modifier.height(64.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(PrivacyColors.CardBackground),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Language,
                            contentDescription = null,
                            tint = PrivacyColors.TextSecondary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "Нет подключённых сайтов",
                        color = PrivacyColors.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Сайты, где Вы войдёте с помощью аккаунта KuoteX, появятся здесь.",
                        color = PrivacyColors.TextSecondary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    siteToDisconnect?.let { site ->
        TelegramStyleDialog(
            onDismissRequest = { siteToDisconnect = null },
            title = "Отключить сайт",
            confirmLabel = "Отключить",
            confirmColor = PrivacyColors.DestructiveRed,
            onConfirm = {
                PrivacySettingsManager.disconnectWebsite(site.id)
                siteToDisconnect = null
                Toast.makeText(context, "${site.domain} отключён", Toast.LENGTH_SHORT).show()
            }
        ) {
            Text(
                text = "Вы уверены, что хотите отвязать ${site.domain} от своего аккаунта KuoteX?",
                color = PrivacyColors.TextPrimary,
                fontSize = 15.sp,
                lineHeight = 21.sp
            )
        }
    }

    if (showDisconnectAllDialog) {
        TelegramStyleDialog(
            onDismissRequest = { showDisconnectAllDialog = false },
            title = "Отключить все сайты",
            confirmLabel = "Отключить",
            confirmColor = PrivacyColors.DestructiveRed,
            onConfirm = {
                PrivacySettingsManager.disconnectAllWebsites()
                showDisconnectAllDialog = false
                Toast.makeText(context, "Все сайты отключены", Toast.LENGTH_SHORT).show()
            }
        ) {
            Text(
                text = "Вы действительно хотите выйти из аккаунта KuoteX на всех подключённых сайтах?",
                color = PrivacyColors.TextPrimary,
                fontSize = 15.sp,
                lineHeight = 21.sp
            )
        }
    }
}

@Composable
private fun AuthorizedWebsiteRow(
    site: AuthorizedWebsite,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("authorized_website_${site.id}")
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color(site.badgeColorHex)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = site.badgeSymbol,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = site.domain,
                color = PrivacyColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = site.dateLabel,
                color = PrivacyColors.TextSecondary,
                fontSize = 13.sp
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "${site.appName}, ${site.browserAndOs}",
            color = PrivacyColors.TextPrimary,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = site.ipAndLocation,
            color = PrivacyColors.TextSecondary,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

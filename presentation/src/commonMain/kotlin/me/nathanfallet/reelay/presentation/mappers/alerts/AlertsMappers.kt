package me.nathanfallet.reelay.presentation.mappers.alerts

import me.nathanfallet.reelay.api.responses.alerts.AlertResponse
import me.nathanfallet.reelay.domain.models.alerts.Alert

fun Alert.toAlertResponse() = AlertResponse(id, accountId, publicationId, kind.name, message, createdAt, acknowledgedAt)

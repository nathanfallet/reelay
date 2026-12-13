{{/* Name of the chart. */}}
{{- define "reelay.name" -}}
{{- default .Chart.Name .Values.nameOverride | trunc 63 | trimSuffix "-" }}
{{- end }}

{{/* Full name of the release's resources: the release name, or <release>-reelay. */}}
{{- define "reelay.fullname" -}}
{{- if .Values.fullnameOverride }}
{{- .Values.fullnameOverride | trunc 63 | trimSuffix "-" }}
{{- else }}
{{- $name := default .Chart.Name .Values.nameOverride }}
{{- if contains $name .Release.Name }}
{{- .Release.Name | trunc 63 | trimSuffix "-" }}
{{- else }}
{{- printf "%s-%s" .Release.Name $name | trunc 63 | trimSuffix "-" }}
{{- end }}
{{- end }}
{{- end }}

{{- define "reelay.labels" -}}
helm.sh/chart: {{ printf "%s-%s" .Chart.Name .Chart.Version | replace "+" "_" | trunc 63 | trimSuffix "-" }}
{{ include "reelay.selectorLabels" . }}
app.kubernetes.io/managed-by: {{ .Release.Service }}
{{- end }}

{{- define "reelay.selectorLabels" -}}
app.kubernetes.io/name: {{ include "reelay.name" . }}
app.kubernetes.io/instance: {{ .Release.Name }}
{{- end }}

{{/*
Name of a bundled Bitnami sub-chart's service and secret, computed the way the sub-chart does:
<release>-<chart>, or the release name alone when it already contains the chart name.
Call with (dict "name" "mysql" "values" .Values.mysql "release" .Release).
*/}}
{{- define "reelay.subchart.fullname" -}}
{{- if .values.fullnameOverride -}}
{{- .values.fullnameOverride | trunc 63 | trimSuffix "-" -}}
{{- else -}}
{{- $name := default .name .values.nameOverride -}}
{{- if contains $name .release.Name -}}
{{- .release.Name | trunc 63 | trimSuffix "-" -}}
{{- else -}}
{{- printf "%s-%s" .release.Name $name | trunc 63 | trimSuffix "-" -}}
{{- end -}}
{{- end -}}
{{- end -}}

{{/* Database: the bundled MySQL, or the external one. */}}
{{- define "reelay.database.host" -}}
{{- if .Values.mysql.enabled -}}
{{- include "reelay.subchart.fullname" (dict "name" "mysql" "values" .Values.mysql "release" .Release) -}}
{{- else -}}
{{- required "database.host is required when mysql.enabled=false" .Values.database.host -}}
{{- end -}}
{{- end -}}

{{- define "reelay.database.port" -}}
{{- if .Values.mysql.enabled -}}3306{{- else -}}{{ .Values.database.port }}{{- end -}}
{{- end -}}

{{- define "reelay.database.name" -}}
{{- if .Values.mysql.enabled -}}{{ .Values.mysql.auth.database }}{{- else -}}{{ .Values.database.name }}{{- end -}}
{{- end -}}

{{- define "reelay.database.user" -}}
{{- if .Values.mysql.enabled -}}
{{- required "mysql.auth.username is required (reelay does not connect as root)" .Values.mysql.auth.username -}}
{{- else -}}
{{- .Values.database.user -}}
{{- end -}}
{{- end -}}

{{- define "reelay.database.passwordSecret" -}}
{{- if .Values.mysql.enabled -}}
{{- .Values.mysql.auth.existingSecret | default (include "reelay.subchart.fullname" (dict "name" "mysql" "values" .Values.mysql "release" .Release)) -}}
{{- else -}}
{{- required "database.existingSecret is required when mysql.enabled=false" .Values.database.existingSecret -}}
{{- end -}}
{{- end -}}

{{- define "reelay.database.passwordKey" -}}
{{- if .Values.mysql.enabled -}}mysql-password{{- else -}}{{ .Values.database.passwordKey }}{{- end -}}
{{- end -}}

{{/* Message broker: the bundled RabbitMQ, or the external one. */}}
{{- define "reelay.messaging.host" -}}
{{- if .Values.rabbitmq.enabled -}}
{{- include "reelay.subchart.fullname" (dict "name" "rabbitmq" "values" .Values.rabbitmq "release" .Release) -}}
{{- else -}}
{{- required "messaging.host is required when rabbitmq.enabled=false" .Values.messaging.host -}}
{{- end -}}
{{- end -}}

{{- define "reelay.messaging.port" -}}
{{- if .Values.rabbitmq.enabled -}}5672{{- else -}}{{ .Values.messaging.port }}{{- end -}}
{{- end -}}

{{- define "reelay.messaging.user" -}}
{{- if .Values.rabbitmq.enabled -}}{{ .Values.rabbitmq.auth.username }}{{- else -}}{{ .Values.messaging.user }}{{- end -}}
{{- end -}}

{{- define "reelay.messaging.passwordSecret" -}}
{{- if .Values.rabbitmq.enabled -}}
{{- .Values.rabbitmq.auth.existingPasswordSecret | default (include "reelay.subchart.fullname" (dict "name" "rabbitmq" "values" .Values.rabbitmq "release" .Release)) -}}
{{- else -}}
{{- required "messaging.existingSecret is required when rabbitmq.enabled=false" .Values.messaging.existingSecret -}}
{{- end -}}
{{- end -}}

{{- define "reelay.messaging.passwordKey" -}}
{{- if .Values.rabbitmq.enabled -}}rabbitmq-password{{- else -}}{{ .Values.messaging.passwordKey }}{{- end -}}
{{- end -}}

{{/* The Secret holding the access token and the encryption key. */}}
{{- define "reelay.authSecret" -}}
{{- .Values.auth.existingSecret | default (include "reelay.fullname" .) -}}
{{- end -}}

{{/* The claim holding the media files. */}}
{{- define "reelay.claimName" -}}
{{- .Values.persistence.existingClaim | default (printf "%s-media" (include "reelay.fullname" .)) -}}
{{- end -}}

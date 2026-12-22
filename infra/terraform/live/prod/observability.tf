import {
  to = aws_cloudwatch_log_group.core
  id = "/ecs/workzenhr-core"
}

import {
  to = aws_cloudwatch_log_group.web
  id = "/ecs/workzenhr-web"
}

import {
  to = aws_cloudwatch_log_group.container_insights
  id = "/aws/ecs/containerinsights/workzenhr/performance"
}

import {
  to = aws_sns_topic.alerts
  # The provider requires the topic ARN as the import ID.
  id = "arn:aws:sns:${var.aws_region}:${var.account_id}:workzenhr-alerts"
}

# Log groups below mirror the live groups (describe-log-groups,
# 2026-12-22): core and web keep 30 days, the ECS Container Insights
# group keeps 1 day. No KMS key is set on any of them.
resource "aws_cloudwatch_log_group" "core" {
  name              = "/ecs/workzenhr-core"
  retention_in_days = 30

  lifecycle {
    prevent_destroy = true
  }
}

resource "aws_cloudwatch_log_group" "web" {
  name              = "/ecs/workzenhr-web"
  retention_in_days = 30

  lifecycle {
    prevent_destroy = true
  }
}

resource "aws_cloudwatch_log_group" "container_insights" {
  name              = "/aws/ecs/containerinsights/workzenhr/performance"
  retention_in_days = 1

  lifecycle {
    prevent_destroy = true
  }
}

# The alerts topic already exists and has one confirmed subscription;
# subscriptions are deliberately not managed here yet.
resource "aws_sns_topic" "alerts" {
  name = "workzenhr-alerts"

  lifecycle {
    prevent_destroy = true
  }
}

# The backend logs "Mail send failed tenant=... to=... subject=..."
# (SmtpMailPortAdapter), so the quoted phrase matches each failure.
resource "aws_cloudwatch_log_metric_filter" "mail_send_failed" {
  name           = "workzenhr-mail-send-failed"
  log_group_name = aws_cloudwatch_log_group.core.name
  pattern        = "\"Mail send failed\""

  metric_transformation {
    name      = "MailSendFailed"
    namespace = "WorkZenHR/Mail"
    value     = "1"
  }
}

resource "aws_cloudwatch_metric_alarm" "mail_send_failed" {
  alarm_name          = "workzenhr-mail-send-failed"
  namespace           = "WorkZenHR/Mail"
  metric_name         = "MailSendFailed"
  statistic           = "Sum"
  period              = 300
  evaluation_periods  = 1
  threshold           = 1
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"
  alarm_actions       = [aws_sns_topic.alerts.arn]
}

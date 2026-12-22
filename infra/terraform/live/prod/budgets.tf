import {
  to = aws_budgets_budget.monthly
  id = "040356032709:My Monthly Cost Budget"
}

# Mirrors the live "My Monthly Cost Budget" (describe-budgets, 2026-12-22):
# 100 USD per month, UnblendedCost, everything except credits and refunds,
# with actual 85%/100% and forecasted 100% notifications.
resource "aws_budgets_budget" "monthly" {
  name              = "My Monthly Cost Budget"
  budget_type       = "COST"
  limit_amount      = "100.0"
  limit_unit        = "USD"
  time_unit         = "MONTHLY"
  time_period_start = "2026-12-01_00:00"
  time_period_end   = "2087-06-15_00:00"
  account_id        = var.account_id
  billing_view_arn  = "arn:aws:billing::${var.account_id}:billingview/primary"
  metrics           = ["UnblendedCost"]

  filter_expression {
    not {
      dimensions {
        key    = "RECORD_TYPE"
        values = ["Credit", "Refund"]
      }
    }
  }

  notification {
    comparison_operator        = "GREATER_THAN"
    notification_type          = "ACTUAL"
    threshold                  = 85
    threshold_type             = "PERCENTAGE"
    subscriber_email_addresses = [var.budget_alert_email]
  }

  notification {
    comparison_operator        = "GREATER_THAN"
    notification_type          = "ACTUAL"
    threshold                  = 100
    threshold_type             = "PERCENTAGE"
    subscriber_email_addresses = [var.budget_alert_email]
  }

  notification {
    comparison_operator        = "GREATER_THAN"
    notification_type          = "FORECASTED"
    threshold                  = 100
    threshold_type             = "PERCENTAGE"
    subscriber_email_addresses = [var.budget_alert_email]
  }

  lifecycle {
    prevent_destroy = true
  }
}

variable "aws_region" {
  type    = string
  default = "ap-south-1"
}

variable "account_id" {
  type = string
}

variable "budget_alert_email" {
  type        = string
  description = "Email address that receives AWS Budget notifications (supplied via TF_VAR_budget_alert_email; never committed)."
  sensitive   = true
}

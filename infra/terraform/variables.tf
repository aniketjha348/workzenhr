variable "aws_region" {
  description = "AWS Region to deploy infrastructure in"
  type        = string
  default     = "ap-south-1"
}

variable "environment" {
  description = "Deployment environment (e.g. production, staging, development)"
  type        = string
  default     = "production"
}

variable "project_name" {
  description = "Name prefix for resource naming and tagging"
  type        = string
  default     = "workzenhr"
}

variable "domain_name" {
  description = "Base root domain name for WorkZenHR multi-tenant platform (maps to NEXT_PUBLIC_APP_ROOT_DOMAIN)"
  type        = string
  default     = "workzenhr.in"
}

variable "vpc_cidr" {
  description = "CIDR block for the WorkZen VPC"
  type        = string
  default     = "10.0.0.0/16"
}

variable "availability_zones" {
  description = "List of Availability Zones for high availability across subnets"
  type        = list(string)
  default     = ["ap-south-1a", "ap-south-1b"]
}

variable "public_subnet_cidrs" {
  description = "CIDR blocks for public subnets (ALB & NAT Gateways)"
  type        = list(string)
  default     = ["10.0.1.0/24", "10.0.2.0/24"]
}

variable "private_subnet_cidrs" {
  description = "CIDR blocks for private subnets (ECS Fargate workloads)"
  type        = list(string)
  default     = ["10.0.10.0/24", "10.0.20.0/24"]
}

variable "database_subnet_cidrs" {
  description = "CIDR blocks for database subnets (PostgreSQL RDS)"
  type        = list(string)
  default     = ["10.0.30.0/24", "10.0.40.0/24"]
}

variable "app_port" {
  description = "Container port exposed by the Next.js standalone application"
  type        = number
  default     = 3000
}

variable "app_image" {
  description = "ECR or Docker Hub container image URL"
  type        = string
  default     = "workzenhr/web:latest"
}

variable "app_count" {
  description = "Desired number of ECS task replicas"
  type        = number
  default     = 4
}

variable "fargate_cpu" {
  description = "CPU units allocated per Fargate task (1024 = 1 vCPU)"
  type        = number
  default     = 1024
}

variable "fargate_memory" {
  description = "Memory in MB allocated per Fargate task (2048 = 2 GB)"
  type        = number
  default     = 2048
}

variable "certificate_arn" {
  description = "ARN of AWS ACM Certificate for the apex and wildcard domain"
  type        = string
}

variable "database_url_secret_arn" {
  description = "Secrets Manager ARN containing the tenant application DATABASE_URL (RLS-enforced role, NOT the database owner)"
  type        = string
}

variable "platform_database_url_secret_arn" {
  description = "Secrets Manager ARN containing the BYPASSRLS platform DATABASE_URL (auth + platform console + cross-tenant sweeps)"
  type        = string
}

variable "session_secret_secret_arn" {
  description = "Secrets Manager ARN containing SESSION_SECRET"
  type        = string
}

variable "razorpay_key_id_secret_arn" {
  description = "Secrets Manager ARN containing RAZORPAY_KEY_ID"
  type        = string
}

variable "razorpay_key_secret_secret_arn" {
  description = "Secrets Manager ARN containing RAZORPAY_KEY_SECRET"
  type        = string
}

variable "razorpay_webhook_secret_secret_arn" {
  description = "Secrets Manager ARN containing RAZORPAY_WEBHOOK_SECRET"
  type        = string
}

variable "otp_ses_from" {
  description = "Verified SES sender address for OTP and transactional email"
  type        = string
  default     = "noreply@workzenhr.in"
}

variable "otp_phone_number_to_pool" {
  description = "Optional AWS End User Messaging phone pool ID for SMS OTP"
  type        = string
  default     = ""
}

variable "alarm_email" {
  description = "Email for CloudWatch alarm notifications. Empty creates no alarms (an alarm without an action is decoration)."
  type        = string
  default     = ""
}

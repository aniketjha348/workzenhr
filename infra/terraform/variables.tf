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

variable "db_instance_class" {
  description = "Database compute instance type"
  type        = string
  default     = "db.t4g.small"
}

variable "db_allocated_storage" {
  description = "Initial storage allocated for PostgreSQL database in GB"
  type        = number
  default     = 20
}

variable "db_max_allocated_storage" {
  description = "Autoscaling storage upper ceiling in GB"
  type        = number
  default     = 100
}

variable "db_name" {
  description = "Initial PostgreSQL database name"
  type        = string
  default     = "workzen_production"
}

variable "db_username" {
  description = "Master administrative username for PostgreSQL"
  type        = string
  default     = "workzen_admin"
}

variable "db_password" {
  description = "Master password for PostgreSQL database"
  type        = string
  sensitive   = true
  default     = "WorkZenProdSecure2026!"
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
  default     = 2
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
  description = "ARN of AWS ACM Certificate for *.workzenhr.in and workzenhr.in (leave empty for HTTP-only demo)"
  type        = string
  default     = ""
}

variable "session_secret" {
  description = "Secret key for encrypting multi-tenant user authentication cookies"
  type        = string
  sensitive   = true
  default     = "workzen_production_secret_must_be_overridden_in_tfvars"
}

variable "supabase_database_url" {
  description = "Supabase PostgreSQL connection string (replaces RDS). Use the pooler URL for serverless: postgresql://postgres.[ref]:[password]@aws-0-[region].pooler.supabase.com:6543/postgres?pgbouncer=true"
  type        = string
  sensitive   = true
  default     = "postgresql://postgres:REPLACE_WITH_SUPABASE_PASSWORD@db.REPLACE_WITH_PROJECT_REF.supabase.co:5432/postgres?sslmode=require"
}

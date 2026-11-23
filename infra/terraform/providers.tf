terraform {
  required_version = ">= 1.5.0"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 5.30"
    }
    random = {
      source  = "hashicorp/random"
      version = "~> 3.6"
    }
  }

  # Production remote backend configuration (uncomment for production use):
  # backend "s3" {
  #   bucket         = "workzen-terraform-state-prod"
  #   key            = "production/workzenhr.tfstate"
  #   region         = "ap-south-1"
  #   dynamodb_table = "workzen-terraform-state-lock"
  #   encrypt        = true
  # }
}

provider "aws" {
  region = var.aws_region

  default_tags {
    tags = {
      Project     = "WorkZenHR"
      Environment = var.environment
      ManagedBy   = "Terraform"
    }
  }
}

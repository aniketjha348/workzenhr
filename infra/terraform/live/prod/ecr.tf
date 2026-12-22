import {
  to = aws_ecr_repository.core
  id = "workzenhr/core"
}

import {
  to = aws_ecr_repository.web
  id = "workzenhr/web"
}

import {
  to = aws_ecr_lifecycle_policy.core
  id = "workzenhr/core"
}

import {
  to = aws_ecr_lifecycle_policy.web
  id = "workzenhr/web"
}

# Values below mirror the live repositories (describe-repositories,
# 2026-12-22): core is IMMUTABLE with scan-on-push, web is MUTABLE without
# scanning. Both use AES256 encryption.
resource "aws_ecr_repository" "core" {
  name                 = "workzenhr/core"
  image_tag_mutability = "IMMUTABLE"

  encryption_configuration {
    encryption_type = "AES256"
  }

  image_scanning_configuration {
    scan_on_push = true
  }

  lifecycle {
    prevent_destroy = true
  }
}

resource "aws_ecr_repository" "web" {
  name                 = "workzenhr/web"
  image_tag_mutability = "MUTABLE"

  encryption_configuration {
    encryption_type = "AES256"
  }

  image_scanning_configuration {
    scan_on_push = false
  }

  lifecycle {
    prevent_destroy = true
  }
}

# Lifecycle policies: expire untagged images after 3 days and keep the last
# 10 tagged images. This is a deliberate pending update - live still has
# 7 days / 30 images; it is applied only after the owner approves the plan.
# With provider 6.75.0 the lifecycle-policy `policy` argument is ForceNew, so
# apply destroys and recreates the policy (a brief no-policy window;
# repositories and images are untouched). See the pre-apply checklist in
# infra/terraform/README.md.
resource "aws_ecr_lifecycle_policy" "core" {
  repository = aws_ecr_repository.core.name

  policy = jsonencode({
    rules = [
      {
        rulePriority = 1
        description  = "Expire untagged images after 3 days"
        selection = {
          tagStatus   = "untagged"
          countType   = "sinceImagePushed"
          countUnit   = "days"
          countNumber = 3
        }
        action = {
          type = "expire"
        }
      },
      {
        rulePriority = 2
        description  = "Keep last 10 tagged images"
        selection = {
          tagStatus      = "tagged"
          tagPatternList = ["*"]
          countType      = "imageCountMoreThan"
          countNumber    = 10
        }
        action = {
          type = "expire"
        }
      },
    ]
  })
}

resource "aws_ecr_lifecycle_policy" "web" {
  repository = aws_ecr_repository.web.name

  policy = jsonencode({
    rules = [
      {
        rulePriority = 1
        description  = "Expire untagged images after 3 days"
        selection = {
          tagStatus   = "untagged"
          countType   = "sinceImagePushed"
          countUnit   = "days"
          countNumber = 3
        }
        action = {
          type = "expire"
        }
      },
      {
        rulePriority = 2
        description  = "Keep last 10 tagged images"
        selection = {
          tagStatus      = "tagged"
          tagPatternList = ["*"]
          countType      = "imageCountMoreThan"
          countNumber    = 10
        }
        action = {
          type = "expire"
        }
      },
    ]
  })
}

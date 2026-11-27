# ==============================================================================
# WorkZenHR - Complete Cloud Infrastructure (AWS)
# ==============================================================================

# Random identifier suffix for globally unique resources (e.g. S3 buckets)
resource "random_id" "suffix" {
  byte_length = 4
}

# ------------------------------------------------------------------------------
# 1. NETWORKING (VPC, Subnets, Gateways, Route Tables)
# ------------------------------------------------------------------------------
resource "aws_vpc" "main" {
  cidr_block           = var.vpc_cidr
  enable_dns_hostnames = true
  enable_dns_support   = true

  tags = {
    Name = "${var.project_name}-${var.environment}-vpc"
  }
}

resource "aws_internet_gateway" "igw" {
  vpc_id = aws_vpc.main.id

  tags = {
    Name = "${var.project_name}-${var.environment}-igw"
  }
}

# Public Subnets (for ALB and NAT Gateways)
resource "aws_subnet" "public" {
  count                   = length(var.public_subnet_cidrs)
  vpc_id                  = aws_vpc.main.id
  cidr_block              = var.public_subnet_cidrs[count.index]
  availability_zone       = var.availability_zones[count.index]
  map_public_ip_on_launch = true

  tags = {
    Name = "${var.project_name}-${var.environment}-public-${var.availability_zones[count.index]}"
    Tier = "Public"
  }
}

# Private Subnets (for ECS Fargate containers)
resource "aws_subnet" "private" {
  count             = length(var.private_subnet_cidrs)
  vpc_id            = aws_vpc.main.id
  cidr_block        = var.private_subnet_cidrs[count.index]
  availability_zone = var.availability_zones[count.index]

  tags = {
    Name = "${var.project_name}-${var.environment}-private-${var.availability_zones[count.index]}"
    Tier = "Private"
  }
}

# Isolated Database Subnets (for PostgreSQL RDS)
resource "aws_subnet" "database" {
  count             = length(var.database_subnet_cidrs)
  vpc_id            = aws_vpc.main.id
  cidr_block        = var.database_subnet_cidrs[count.index]
  availability_zone = var.availability_zones[count.index]

  tags = {
    Name = "${var.project_name}-${var.environment}-db-${var.availability_zones[count.index]}"
    Tier = "Database"
  }
}

# Elastic IP for NAT Gateway - REMOVED (no NAT; ECS uses public subnets with public IP)
# NAT Gateway - REMOVED (cost saving; Supabase + ECR reachable via public subnets)

# Public Route Table
resource "aws_route_table" "public" {
  vpc_id = aws_vpc.main.id

  route {
    cidr_block = "0.0.0.0/0"
    gateway_id = aws_internet_gateway.igw.id
  }

  tags = {
    Name = "${var.project_name}-${var.environment}-public-rt"
  }
}

resource "aws_route_table_association" "public" {
  count          = length(var.public_subnet_cidrs)
  subnet_id      = aws_subnet.public[count.index].id
  route_table_id = aws_route_table.public.id
}

# Private Route Table - now routes directly via IGW (no NAT; ECS in public subnets)
resource "aws_route_table" "private" {
  vpc_id = aws_vpc.main.id

  route {
    cidr_block = "0.0.0.0/0"
    gateway_id = aws_internet_gateway.igw.id
  }

  tags = {
    Name = "${var.project_name}-${var.environment}-private-rt"
  }
}

resource "aws_route_table_association" "private" {
  count          = length(var.private_subnet_cidrs)
  subnet_id      = aws_subnet.private[count.index].id
  route_table_id = aws_route_table.private.id
}

# Database Route Table (Isolated, no internet route)
resource "aws_route_table" "database" {
  vpc_id = aws_vpc.main.id

  tags = {
    Name = "${var.project_name}-${var.environment}-database-rt"
  }
}

resource "aws_route_table_association" "database" {
  count          = length(var.database_subnet_cidrs)
  subnet_id      = aws_subnet.database[count.index].id
  route_table_id = aws_route_table.database.id
}

# Database subnet group - REMOVED (using Supabase for PostgreSQL)

# ------------------------------------------------------------------------------
# 2. SECURITY GROUPS
# ------------------------------------------------------------------------------

# Application Load Balancer Security Group
resource "aws_security_group" "alb" {
  name        = "${var.project_name}-${var.environment}-alb-sg"
  description = "Allow inbound HTTP/HTTPS traffic from internet"
  vpc_id      = aws_vpc.main.id

  ingress {
    description = "HTTP from anywhere"
    from_port   = 80
    to_port     = 80
    protocol    = "tcp"
    cidr_blocks = ["0.0.0.0/0"]
  }

  ingress {
    description = "HTTPS from anywhere"
    from_port   = 443
    to_port     = 443
    protocol    = "tcp"
    cidr_blocks = ["0.0.0.0/0"]
  }

  egress {
    description = "Allow all outbound traffic"
    from_port   = 0
    to_port     = 0
    protocol    = "-1"
    cidr_blocks = ["0.0.0.0/0"]
  }

  tags = {
    Name = "${var.project_name}-${var.environment}-alb-sg"
  }
}

# ECS Fargate Service Security Group
resource "aws_security_group" "ecs" {
  name        = "${var.project_name}-${var.environment}-ecs-sg"
  description = "Allow inbound HTTP traffic only from ALB"
  vpc_id      = aws_vpc.main.id

  ingress {
    description     = "Traffic from ALB"
    from_port       = var.app_port
    to_port         = var.app_port
    protocol        = "tcp"
    security_groups = [aws_security_group.alb.id]
  }

  egress {
    description = "Allow all outbound traffic"
    from_port   = 0
    to_port     = 0
    protocol    = "-1"
    cidr_blocks = ["0.0.0.0/0"]
  }

  tags = {
    Name = "${var.project_name}-${var.environment}-ecs-sg"
  }
}

# RDS PostgreSQL Security Group - REMOVED (using Supabase for PostgreSQL)

# Shared Redis for distributed rate limiting, locks, and queues.
resource "aws_security_group" "redis" {
  name        = "${var.project_name}-${var.environment}-redis-sg"
  description = "Allow Redis access only from ECS tasks"
  vpc_id      = aws_vpc.main.id

  ingress {
    description     = "Redis from ECS"
    from_port       = 6379
    to_port         = 6379
    protocol        = "tcp"
    security_groups = [aws_security_group.ecs.id]
  }

  egress {
    from_port   = 0
    to_port     = 0
    protocol    = "-1"
    cidr_blocks = ["0.0.0.0/0"]
  }
}

resource "aws_elasticache_subnet_group" "redis" {
  name       = "${var.project_name}-${var.environment}-redis"
  subnet_ids = aws_subnet.database[*].id
}

resource "aws_elasticache_cluster" "redis" {
  cluster_id           = "${var.project_name}-${var.environment}-redis"
  engine               = "redis"
  engine_version       = "7.1"
  node_type            = "cache.t4g.micro"
  num_cache_nodes      = 1
  parameter_group_name = "default.redis7"
  subnet_group_name    = aws_elasticache_subnet_group.redis.name
  security_group_ids   = [aws_security_group.redis.id]
  port                 = 6379

  tags = {
    Name = "${var.project_name}-${var.environment}-redis"
  }
}

# ------------------------------------------------------------------------------
# 3. S3 STORAGE FOR MULTI-TENANT DOCUMENTS & ASSETS
# ------------------------------------------------------------------------------
resource "aws_s3_bucket" "documents" {
  bucket        = "${var.project_name}-documents-${var.environment}-${random_id.suffix.hex}"
  force_destroy = false

  tags = {
    Name = "${var.project_name}-documents-${var.environment}"
  }
}

resource "aws_s3_bucket_versioning" "documents" {
  bucket = aws_s3_bucket.documents.id
  versioning_configuration {
    status = "Enabled"
  }
}

resource "aws_s3_bucket_server_side_encryption_configuration" "documents" {
  bucket = aws_s3_bucket.documents.id

  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
}

resource "aws_s3_bucket_public_access_block" "documents" {
  bucket = aws_s3_bucket.documents.id

  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

# Deny every request that is not HTTPS. The app only ever talks to S3 over TLS,
# so this closes the one plaintext path to payslips and employee documents.
resource "aws_s3_bucket_policy" "documents_tls_only" {
  bucket     = aws_s3_bucket.documents.id
  depends_on = [aws_s3_bucket_public_access_block.documents]

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Sid       = "DenyInsecureTransport"
      Effect    = "Deny"
      Principal = "*"
      Action    = "s3:*"
      Resource = [
        aws_s3_bucket.documents.arn,
        "${aws_s3_bucket.documents.arn}/*"
      ]
      Condition = {
        Bool = { "aws:SecureTransport" = "false" }
      }
    }]
  })
}

# Uploads are presigned PUTs: a browser that abandons an upload leaves parts
# behind forever, and every version of every payslip is retained. Both are
# unbounded growth on a bucket nobody watches.
resource "aws_s3_bucket_lifecycle_configuration" "documents" {
  bucket = aws_s3_bucket.documents.id

  rule {
    id     = "abort-incomplete-multipart"
    status = "Enabled"

    filter {}

    abort_incomplete_multipart_upload {
      days_after_initiation = 7
    }
  }

  rule {
    id     = "expire-old-versions"
    status = "Enabled"

    filter {}

    noncurrent_version_expiration {
      noncurrent_days = 90
    }
  }
}

# RDS PostgreSQL - REMOVED (using Supabase for PostgreSQL)
# Database URLs are injected from Secrets Manager by the ECS task definition.

# ------------------------------------------------------------------------------
# 5. ECS FARGATE CLUSTER & APPLICATION SERVICE
# ------------------------------------------------------------------------------
resource "aws_ecs_cluster" "main" {
  name = "${var.project_name}-${var.environment}-cluster"

  setting {
    name  = "containerInsights"
    value = "enabled"
  }

  tags = {
    Name = "${var.project_name}-${var.environment}-cluster"
  }
}

resource "aws_cloudwatch_log_group" "ecs" {
  name              = "/ecs/${var.project_name}-${var.environment}"
  retention_in_days = 30

  tags = {
    Name = "${var.project_name}-${var.environment}-logs"
  }
}

# IAM Role for ECS Task Execution (pull images, send logs)
resource "aws_iam_role" "ecs_execution_role" {
  name = "${var.project_name}-${var.environment}-ecs-execution-role"

  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Action = "sts:AssumeRole"
        Effect = "Allow"
        Principal = {
          Service = "ecs-tasks.amazonaws.com"
        }
      }
    ]
  })
}

resource "aws_iam_role_policy_attachment" "ecs_execution_role_policy" {
  role       = aws_iam_role.ecs_execution_role.name
  policy_arn = "arn:aws:iam::aws:policy/service-role/AmazonECSTaskExecutionRolePolicy"
}

resource "aws_iam_role_policy" "ecs_execution_secrets" {
  name = "${var.project_name}-${var.environment}-ecs-execution-secrets"
  role = aws_iam_role.ecs_execution_role.id

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect = "Allow"
        Action = ["secretsmanager:GetSecretValue"]
        Resource = [
          var.database_url_secret_arn,
          var.platform_database_url_secret_arn,
          var.session_secret_secret_arn,
          var.razorpay_key_id_secret_arn,
          var.razorpay_key_secret_secret_arn,
          var.razorpay_webhook_secret_secret_arn,
        ]
      }
    ]
  })
}

# IAM Role for Task Runtime (S3 access for tenant documents)
resource "aws_iam_role" "ecs_task_role" {
  name = "${var.project_name}-${var.environment}-ecs-task-role"

  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Action = "sts:AssumeRole"
        Effect = "Allow"
        Principal = {
          Service = "ecs-tasks.amazonaws.com"
        }
      }
    ]
  })
}

resource "aws_iam_policy" "ecs_s3_policy" {
  name        = "${var.project_name}-${var.environment}-ecs-s3-policy"
  description = "Grant ECS task access to WorkZenHR document storage S3 bucket"

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect = "Allow"
        Action = [
          "s3:GetObject",
          "s3:PutObject",
          "s3:DeleteObject",
          "s3:ListBucket"
        ]
        Resource = [
          aws_s3_bucket.documents.arn,
          "${aws_s3_bucket.documents.arn}/*"
        ]
      }
    ]
  })
}

resource "aws_iam_role_policy_attachment" "ecs_s3_policy_attachment" {
  role       = aws_iam_role.ecs_task_role.name
  policy_arn = aws_iam_policy.ecs_s3_policy.arn
}

resource "aws_iam_policy" "ecs_messaging_policy" {
  name        = "${var.project_name}-${var.environment}-ecs-messaging-policy"
  description = "Allow ECS tasks to send OTP email through SES and SMS through AWS End User Messaging"

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect   = "Allow"
        Action   = ["ses:SendEmail", "ses:SendRawEmail"]
        Resource = "*"
      },
      {
        Effect   = "Allow"
        Action   = ["sms:SendTextMessage"]
        Resource = "*"
      }
    ]
  })
}

resource "aws_iam_role_policy_attachment" "ecs_messaging_policy_attachment" {
  role       = aws_iam_role.ecs_task_role.name
  policy_arn = aws_iam_policy.ecs_messaging_policy.arn
}

# ECS Task Definition
resource "aws_ecs_task_definition" "app" {
  family                   = "${var.project_name}-${var.environment}-app"
  network_mode             = "awsvpc"
  requires_compatibilities = ["FARGATE"]
  cpu                      = tostring(var.fargate_cpu)
  memory                   = tostring(var.fargate_memory)
  execution_role_arn       = aws_iam_role.ecs_execution_role.arn
  task_role_arn            = aws_iam_role.ecs_task_role.arn

  lifecycle {
    precondition {
      condition     = var.environment != "production" || var.certificate_arn != ""
      error_message = "Production requires certificate_arn so the load balancer cannot serve plain HTTP."
    }
    precondition {
      condition     = var.environment != "production" || (var.database_url_secret_arn != "" && var.platform_database_url_secret_arn != "" && var.session_secret_secret_arn != "")
      error_message = "Production requires Secrets Manager ARNs for database and session credentials."
    }
    precondition {
      condition     = var.environment != "production" || (var.razorpay_key_id_secret_arn != "" && var.razorpay_key_secret_secret_arn != "" && var.razorpay_webhook_secret_secret_arn != "")
      error_message = "Production requires Secrets Manager ARNs for Razorpay credentials."
    }
  }

  container_definitions = jsonencode([
    {
      name      = "web"
      image     = var.app_image
      essential = true
      portMappings = [
        {
          containerPort = var.app_port
          hostPort      = var.app_port
          protocol      = "tcp"
        }
      ]
      environment = [
        {
          name  = "NODE_ENV"
          value = "production"
        },
        {
          name  = "PORT"
          value = tostring(var.app_port)
        },
        {
          name  = "HOSTNAME"
          value = "0.0.0.0"
        },
        {
          name  = "NEXT_PUBLIC_APP_ROOT_DOMAIN"
          value = var.domain_name
        },
        {
          name  = "NEXT_PUBLIC_APP_URL"
          value = "https://${var.domain_name}"
        },
        {
          name  = "APP_DOMAIN"
          value = var.domain_name
        },
        {
          name  = "COOKIE_DOMAIN"
          value = ".${var.domain_name}"
        },
        {
          name  = "AUTH_COOKIE_SECURE"
          value = "true"
        },
        {
          # One ALB in front of the task: without this every rate limit keys on
          # the ALB's private address and one client exhausts the bucket for all.
          name  = "TRUSTED_PROXY_HOPS"
          value = "1"
        },
        {
          name  = "S3_BUCKET_NAME"
          value = aws_s3_bucket.documents.id
        },
        {
          name  = "S3_REGION"
          value = var.aws_region
        },
        {
          name  = "OTP_AWS_SES_REGION"
          value = var.aws_region
        },
        {
          name  = "OTP_SES_FROM"
          value = var.otp_ses_from
        },
        {
          name  = "OTP_AWS_PHONE_REGION"
          value = var.aws_region
        },
        {
          name  = "OTP_PHONE_NUMBER_TO_POOL"
          value = var.otp_phone_number_to_pool
        },
        {
          name  = "REDIS_URL"
          value = "redis://${aws_elasticache_cluster.redis.cache_nodes[0].address}:${aws_elasticache_cluster.redis.port}"
        }
      ]
      secrets = [
        { name = "DATABASE_URL", valueFrom = var.database_url_secret_arn },
        { name = "PLATFORM_DATABASE_URL", valueFrom = var.platform_database_url_secret_arn },
        { name = "SESSION_SECRET", valueFrom = var.session_secret_secret_arn },
        { name = "RAZORPAY_KEY_ID", valueFrom = var.razorpay_key_id_secret_arn },
        { name = "RAZORPAY_KEY_SECRET", valueFrom = var.razorpay_key_secret_secret_arn },
        { name = "RAZORPAY_WEBHOOK_SECRET", valueFrom = var.razorpay_webhook_secret_secret_arn }
      ]
      logConfiguration = {
        logDriver = "awslogs"
        options = {
          "awslogs-group"         = aws_cloudwatch_log_group.ecs.name
          "awslogs-region"        = var.aws_region
          "awslogs-stream-prefix" = "web"
        }
      }
    },
    # Background worker: same image, same DB, no ports. Without this container
    # the payroll queue has no consumer in production — the web container would
    # answer 202 and the run would never fill. It is non-essential on purpose:
    # if it dies the task keeps serving, and the app's consumer probe
    # (hasPayrollConsumer) falls back to computing payroll inside the request.
    {
      name      = "worker"
      image     = var.app_image
      essential = false
      command   = ["node", "/app/worker.mjs"]
      # SIGTERM drains the queue, but a run in flight needs longer than the 30s
      # default before ECS escalates to SIGKILL and strands it IN_PROGRESS.
      stopTimeout = 60
      restartPolicy = {
        enabled          = true
        ignoredExitCodes = []
      }
      environment = [
        {
          name  = "NODE_ENV"
          value = "production"
        },
        {
          name  = "ENABLE_WORKZEN_WORKERS"
          value = "true"
        },
        {
          name  = "PAYROLL_WORKER_CONCURRENCY"
          value = "2"
        },
        {
          name  = "REDIS_URL"
          value = "redis://${aws_elasticache_cluster.redis.cache_nodes[0].address}:${aws_elasticache_cluster.redis.port}"
        }
      ]
      secrets = [
        { name = "DATABASE_URL", valueFrom = var.database_url_secret_arn },
        { name = "PLATFORM_DATABASE_URL", valueFrom = var.platform_database_url_secret_arn },
        { name = "SESSION_SECRET", valueFrom = var.session_secret_secret_arn }
      ]
      logConfiguration = {
        logDriver = "awslogs"
        options = {
          "awslogs-group"         = aws_cloudwatch_log_group.ecs.name
          "awslogs-region"        = var.aws_region
          "awslogs-stream-prefix" = "worker"
        }
      }
    }
  ])

  tags = {
    Name = "${var.project_name}-${var.environment}-task-def"
  }
}

# ECS Fargate Service
resource "aws_ecs_service" "web" {
  name            = "${var.project_name}-${var.environment}-service"
  cluster         = aws_ecs_cluster.main.id
  task_definition = aws_ecs_task_definition.app.arn
  desired_count   = var.app_count
  launch_type     = "FARGATE"

  deployment_circuit_breaker {
    enable   = true
    rollback = true
  }

  # Faster rollouts: don't wait 300s to drain replaced targets, and don't start
  # ALB health checks against a task that is still booting.
  health_check_grace_period_seconds = 60

  network_configuration {
    subnets          = aws_subnet.public[*].id
    security_groups  = [aws_security_group.ecs.id]
    assign_public_ip = true
  }

  load_balancer {
    target_group_arn = aws_lb_target_group.app.arn
    container_name   = "web"
    container_port   = var.app_port
  }

  depends_on = [
    aws_lb_listener.http,
    aws_lb_listener.https
  ]

  tags = {
    Name = "${var.project_name}-${var.environment}-ecs-service"
  }
}

# ------------------------------------------------------------------------------
# 6. APPLICATION LOAD BALANCER & WILDCARD SUBDOMAIN ROUTING (*.workzenhr.in)
# ------------------------------------------------------------------------------
resource "aws_lb" "main" {
  name               = "${var.project_name}-${var.environment}-alb"
  internal           = false
  load_balancer_type = "application"
  security_groups    = [aws_security_group.alb.id]
  subnets            = aws_subnet.public[*].id

  enable_deletion_protection = var.environment == "production" ? true : false

  # Drop malformed/duplicated headers at the edge instead of forwarding them
  # (request-smuggling hardening; AWS default keeps them).
  drop_invalid_header_fields = true

  tags = {
    Name = "${var.project_name}-${var.environment}-alb"
  }
}

# Target Group pointing to ECS Tasks
resource "aws_lb_target_group" "app" {
  name        = "${var.project_name}-${var.environment}-tg"
  port        = var.app_port
  protocol    = "HTTP"
  vpc_id      = aws_vpc.main.id
  target_type = "ip"

  # Replaced targets drain in 30s instead of the 300s default; cuts ~4.5min/rollout.
  # Attribute, not a block: `deregistration_delay { ... }` fails validate.
  deregistration_delay = 30

  health_check {
    enabled  = true
    path     = "/api/v1/platform/health"
    port     = tostring(var.app_port)
    protocol = "HTTP"
    # The health route answers 200. A 3xx here means the app is misrouting, not healthy.
    matcher             = "200"
    interval            = 30
    timeout             = 5
    healthy_threshold   = 2
    unhealthy_threshold = 3
  }

  tags = {
    Name = "${var.project_name}-${var.environment}-tg"
  }
}

# HTTP Listener (Port 80)
# Redirects to HTTPS when certificate_arn is configured, or forwards directly if not
resource "aws_lb_listener" "http" {
  load_balancer_arn = aws_lb.main.arn
  port              = 80
  protocol          = "HTTP"

  default_action {
    type = var.certificate_arn != "" ? "redirect" : "forward"

    dynamic "redirect" {
      for_each = var.certificate_arn != "" ? [1] : []
      content {
        port        = "443"
        protocol    = "HTTPS"
        status_code = "HTTP_301"
      }
    }

    target_group_arn = var.certificate_arn == "" ? aws_lb_target_group.app.arn : null
  }
}

# HTTPS Listener (Port 443) - created when certificate_arn is present
resource "aws_lb_listener" "https" {
  count             = var.certificate_arn != "" ? 1 : 0
  load_balancer_arn = aws_lb.main.arn
  port              = 443
  protocol          = "HTTPS"
  ssl_policy        = "ELBSecurityPolicy-TLS13-1-2-2021-06"
  certificate_arn   = var.certificate_arn

  default_action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.app.arn
  }
}

# ALB Listener Rule for Wildcard Subdomains (*.workzenhr.in and workzenhr.in)
resource "aws_lb_listener_rule" "wildcard_subdomain" {
  listener_arn = var.certificate_arn != "" ? aws_lb_listener.https[0].arn : aws_lb_listener.http.arn
  priority     = 10

  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.app.arn
  }

  condition {
    host_header {
      values = [
        var.domain_name,
        "*.${var.domain_name}"
      ]
    }
  }
}

# ---------------------------------------------------------------------------
# RLS needs two different database roles:
#   DATABASE_URL          -> plain login role, NOT the owner (RLS enforced)
#   PLATFORM_DATABASE_URL -> owner / BYPASSRLS role (auth + platform console read
#                            tenant rows before a tenant context exists)
# Sharing one role either makes the RLS migration decorative (owner/superuser) or
# breaks tenant login (owner under FORCE ROW LEVEL SECURITY).
# ---------------------------------------------------------------------------
check "rls_planes_use_separate_roles" {
  assert {
    condition     = var.database_url_secret_arn != var.platform_database_url_secret_arn
    error_message = "database_url_secret_arn and platform_database_url_secret_arn must be different secrets: the tenant plane needs an RLS-enforced role and the platform plane a BYPASSRLS role (see doc/POSTGRES_RLS.md)."
  }
}

# ------------------------------------------------------------------------------
# ECS Application Auto Scaling: target tracking on CPU.
# ------------------------------------------------------------------------------
resource "aws_appautoscaling_target" "web" {
  max_capacity       = 8
  min_capacity       = 2
  resource_id        = "service/${aws_ecs_cluster.main.name}/${aws_ecs_service.web.name}"
  scalable_dimension = "ecs:service:DesiredCount"
  service_namespace  = "ecs"
}

resource "aws_appautoscaling_policy" "web_cpu" {
  name               = "${var.project_name}-${var.environment}-cpu-target"
  policy_type        = "TargetTrackingScaling"
  resource_id        = aws_appautoscaling_target.web.resource_id
  scalable_dimension = aws_appautoscaling_target.web.scalable_dimension
  service_namespace  = aws_appautoscaling_target.web.service_namespace

  target_tracking_scaling_policy_configuration {
    predefined_metric_specification {
      predefined_metric_type = "ECSServiceAverageCPUUtilization"
    }
    target_value       = 60
    scale_out_cooldown = 60
    scale_in_cooldown  = 300
  }
}

# ------------------------------------------------------------------------------
# Opt-in alerting. There is no alarm by default because an alarm without an
# action is decoration; set alarm_email and the three failure modes that page
# someone (edge 5xx, app 5xx, tasks failing health checks) get an SNS topic.
# ------------------------------------------------------------------------------
locals {
  alarms_enabled = var.alarm_email == "" ? 0 : 1
}

resource "aws_sns_topic" "alerts" {
  count = local.alarms_enabled
  name  = "${var.project_name}-${var.environment}-alerts"
}

resource "aws_sns_topic_subscription" "alerts_email" {
  count     = local.alarms_enabled
  topic_arn = aws_sns_topic.alerts[0].arn
  protocol  = "email"
  endpoint  = var.alarm_email
}

resource "aws_cloudwatch_metric_alarm" "alb_5xx" {
  count               = local.alarms_enabled
  alarm_name          = "${var.project_name}-${var.environment}-alb-5xx"
  alarm_description   = "The load balancer returned 5xx: nothing is answering on 443."
  namespace           = "AWS/ApplicationELB"
  metric_name         = "HTTPCode_ELB_5XX_Count"
  statistic           = "Sum"
  period              = 60
  evaluation_periods  = 2
  threshold           = 5
  comparison_operator = "GreaterThanThreshold"
  treat_missing_data  = "notBreaching"
  dimensions          = { LoadBalancer = aws_lb.main.arn_suffix }
  alarm_actions       = [aws_sns_topic.alerts[0].arn]
  ok_actions          = [aws_sns_topic.alerts[0].arn]
}

resource "aws_cloudwatch_metric_alarm" "target_5xx" {
  count               = local.alarms_enabled
  alarm_name          = "${var.project_name}-${var.environment}-app-5xx"
  alarm_description   = "The Next.js server answered 5xx: check the web container log group."
  namespace           = "AWS/ApplicationELB"
  metric_name         = "HTTPCode_Target_5XX_Count"
  statistic           = "Sum"
  period              = 60
  evaluation_periods  = 2
  threshold           = 5
  comparison_operator = "GreaterThanThreshold"
  treat_missing_data  = "notBreaching"
  dimensions = {
    LoadBalancer = aws_lb.main.arn_suffix
    TargetGroup  = aws_lb_target_group.app.arn_suffix
  }
  alarm_actions = [aws_sns_topic.alerts[0].arn]
  ok_actions    = [aws_sns_topic.alerts[0].arn]
}

resource "aws_cloudwatch_metric_alarm" "unhealthy_hosts" {
  count               = local.alarms_enabled
  alarm_name          = "${var.project_name}-${var.environment}-unhealthy-tasks"
  alarm_description   = "Every task is failing the health check; the service is down."
  namespace           = "AWS/ApplicationELB"
  metric_name         = "UnHealthyHostCount"
  statistic           = "Maximum"
  period              = 60
  evaluation_periods  = 2
  threshold           = 0
  comparison_operator = "GreaterThanThreshold"
  treat_missing_data  = "notBreaching"
  dimensions = {
    LoadBalancer = aws_lb.main.arn_suffix
    TargetGroup  = aws_lb_target_group.app.arn_suffix
  }
  alarm_actions = [aws_sns_topic.alerts[0].arn]
  ok_actions    = [aws_sns_topic.alerts[0].arn]
}

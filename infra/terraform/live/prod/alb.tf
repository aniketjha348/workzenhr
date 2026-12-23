# S2: the live ALB, listeners, rules, target groups, the attached ACM
# certificate and the two application security groups.
#
# Import-first: the import blocks adopt the running resources into the new
# state; nothing is recreated. The final plan must be zero-diff before any
# apply (owner approval required).

import {
  to = aws_lb.main
  id = "arn:aws:elasticloadbalancing:ap-south-1:040356032709:loadbalancer/app/workzenhr-alb/3629de9304557534"
}

import {
  to = aws_lb_listener.https
  id = "arn:aws:elasticloadbalancing:ap-south-1:040356032709:listener/app/workzenhr-alb/3629de9304557534/36642da940d56d3c"
}

import {
  to = aws_lb_listener.http
  id = "arn:aws:elasticloadbalancing:ap-south-1:040356032709:listener/app/workzenhr-alb/3629de9304557534/c806fe28c359e3ae"
}

import {
  to = aws_lb_listener_rule.api_path
  id = "arn:aws:elasticloadbalancing:ap-south-1:040356032709:listener-rule/app/workzenhr-alb/3629de9304557534/36642da940d56d3c/cad393e394de3fb4"
}

import {
  to = aws_lb_listener_rule.api_host
  id = "arn:aws:elasticloadbalancing:ap-south-1:040356032709:listener-rule/app/workzenhr-alb/3629de9304557534/36642da940d56d3c/4f3711f17f6e15cd"
}

import {
  to = aws_lb_target_group.web
  id = "arn:aws:elasticloadbalancing:ap-south-1:040356032709:targetgroup/workzenhr-web-tg/1f08a079ae05f701"
}

import {
  to = aws_lb_target_group.core
  id = "arn:aws:elasticloadbalancing:ap-south-1:040356032709:targetgroup/workzenhr-core-java-tg/0b0932814be69a9a"
}

import {
  to = aws_acm_certificate.main
  id = "arn:aws:acm:ap-south-1:040356032709:certificate/7544e07e-eeb6-4410-978f-9fbf5b30ae78"
}

import {
  to = aws_security_group.alb
  id = "sg-093bc6e381a498a9e"
}

import {
  to = aws_security_group.ecs
  id = "sg-01e7ff64e3d16c7d3"
}

data "aws_vpc" "main" {
  id = "vpc-07223325136b4b9d8"
}

data "aws_subnet" "az_a" {
  id = "subnet-0013b9832d0929440"
}

data "aws_subnet" "az_b" {
  id = "subnet-08d93702ffc9dd5e6"
}

# ---------------------------------------------------------------------------
# ACM certificate (DNS-validated, already ISSUED; validation records live at
# Cloudflare and are not managed here).
# ---------------------------------------------------------------------------

resource "aws_acm_certificate" "main" {
  domain_name               = "workzenhr.in"
  validation_method         = "DNS"
  subject_alternative_names = ["api.workzenhr.in"]
}

# ---------------------------------------------------------------------------
# Security groups
# ---------------------------------------------------------------------------

resource "aws_security_group" "alb" {
  name        = "workzenhr-alb-sg"
  description = "WorkZenHR ALB"
  vpc_id      = data.aws_vpc.main.id

  ingress {
    from_port   = 80
    to_port     = 80
    protocol    = "tcp"
    cidr_blocks = ["0.0.0.0/0"]
  }

  ingress {
    from_port   = 443
    to_port     = 443
    protocol    = "tcp"
    cidr_blocks = ["0.0.0.0/0"]
  }

  egress {
    from_port   = 0
    to_port     = 0
    protocol    = "-1"
    cidr_blocks = ["0.0.0.0/0"]
  }
}

resource "aws_security_group" "ecs" {
  name        = "workzenhr-ecs-sg"
  description = "WorkZenHR ECS tasks"
  vpc_id      = data.aws_vpc.main.id

  ingress {
    from_port       = 3000
    to_port         = 3000
    protocol        = "tcp"
    security_groups = [aws_security_group.alb.id]
  }

  ingress {
    from_port       = 3001
    to_port         = 3001
    protocol        = "tcp"
    security_groups = [aws_security_group.alb.id]
  }

  ingress {
    from_port       = 3041
    to_port         = 3041
    protocol        = "tcp"
    security_groups = [aws_security_group.alb.id]
  }

  # Relay API producer -> notify (kept for the retired notify service).
  ingress {
    from_port   = 3041
    to_port     = 3041
    protocol    = "tcp"
    self        = true
    description = "WorkZenHR-relay-API-producer-to-notify-NET-01"
  }

  ingress {
    from_port = 6379
    to_port   = 6379
    protocol  = "tcp"
    self      = true
  }

  ingress {
    from_port       = 8081
    to_port         = 8081
    protocol        = "tcp"
    security_groups = [aws_security_group.alb.id]
  }

  egress {
    from_port   = 0
    to_port     = 0
    protocol    = "-1"
    cidr_blocks = ["0.0.0.0/0"]
  }
}

# ---------------------------------------------------------------------------
# Load balancer, target groups, listeners and routing rules
# ---------------------------------------------------------------------------

resource "aws_lb" "main" {
  name                       = "workzenhr-alb"
  internal                   = false
  load_balancer_type         = "application"
  security_groups            = [aws_security_group.alb.id]
  subnets                    = [data.aws_subnet.az_a.id, data.aws_subnet.az_b.id]
  enable_deletion_protection = true
  idle_timeout               = 60
  enable_http2               = true
  desync_mitigation_mode     = "defensive"
  xff_header_processing_mode = "append"

  access_logs {
    bucket  = "workzenhr-alb-logs-040356032709"
    prefix  = "alb"
    enabled = true
  }
}

resource "aws_lb_target_group" "web" {
  name                 = "workzenhr-web-tg"
  port                 = 3000
  protocol             = "HTTP"
  target_type          = "ip"
  vpc_id               = data.aws_vpc.main.id
  deregistration_delay = 300

  health_check {
    enabled             = true
    healthy_threshold   = 2
    interval            = 30
    matcher             = "200"
    path                = "/"
    port                = "traffic-port"
    protocol            = "HTTP"
    timeout             = 5
    unhealthy_threshold = 3
  }

  stickiness {
    enabled         = false
    type            = "lb_cookie"
    cookie_duration = 86400
  }
}

resource "aws_lb_target_group" "core" {
  name                 = "workzenhr-core-java-tg"
  port                 = 3001
  protocol             = "HTTP"
  target_type          = "ip"
  vpc_id               = data.aws_vpc.main.id
  deregistration_delay = 300

  health_check {
    enabled             = true
    healthy_threshold   = 2
    interval            = 30
    matcher             = "200"
    path                = "/actuator/health/readiness"
    port                = "8081"
    protocol            = "HTTP"
    timeout             = 5
    unhealthy_threshold = 5
  }

  stickiness {
    enabled         = false
    type            = "lb_cookie"
    cookie_duration = 86400
  }
}

resource "aws_lb_listener" "https" {
  load_balancer_arn = aws_lb.main.arn
  port              = 443
  protocol          = "HTTPS"
  ssl_policy        = "ELBSecurityPolicy-TLS13-1-2-2021-06"
  certificate_arn   = aws_acm_certificate.main.arn

  default_action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.web.arn

    forward {
      target_group {
        arn    = aws_lb_target_group.web.arn
        weight = 1
      }
    }
  }
}

resource "aws_lb_listener" "http" {
  load_balancer_arn = aws_lb.main.arn
  port              = 80
  protocol          = "HTTP"

  default_action {
    type = "redirect"

    redirect {
      host        = "#{host}"
      path        = "/#{path}"
      port        = "443"
      protocol    = "HTTPS"
      query       = "#{query}"
      status_code = "HTTP_301"
    }
  }
}

resource "aws_lb_listener_rule" "api_path" {
  listener_arn = aws_lb_listener.https.arn
  priority     = 5

  action {
    type = "forward"

    forward {
      target_group {
        arn    = aws_lb_target_group.core.arn
        weight = 1
      }
    }
  }

  condition {
    path_pattern {
      values = ["/api/*"]
    }
  }
}

resource "aws_lb_listener_rule" "api_host" {
  listener_arn = aws_lb_listener.https.arn
  priority     = 16

  action {
    type = "forward"

    forward {
      target_group {
        arn    = aws_lb_target_group.core.arn
        weight = 1
      }
    }
  }

  condition {
    host_header {
      values = ["api.workzenhr.in"]
    }
  }
}

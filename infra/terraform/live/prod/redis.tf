# S4: adopt the live ElastiCache Redis (replication group, subnet group,
# parameter group) and its security group.
#
# Encryption is NOT changed here: at-rest encryption cannot be enabled in
# place, so it is a separate approved maintenance cutover (spec resolution 2).

import {
  to = aws_elasticache_replication_group.redis
  id = "workzenhr-redis"
}

import {
  to = aws_elasticache_subnet_group.redis
  id = "workzenhr-redis"
}

import {
  to = aws_elasticache_parameter_group.redis7
  id = "workzenhr-redis7"
}

import {
  to = aws_security_group.redis
  id = "sg-072f0bd09e61790a1"
}

data "aws_subnet" "az_c" {
  id = "subnet-0866a4d31daa03a3d"
}

resource "aws_elasticache_parameter_group" "redis7" {
  name        = "workzenhr-redis7"
  family      = "redis7"
  description = "workzenhr Redis 7 - BullMQ requires noeviction (job data must never be evicted)"

  parameter {
    name  = "maxmemory-policy"
    value = "noeviction"
  }

  lifecycle {
    prevent_destroy = true
  }
}

resource "aws_elasticache_subnet_group" "redis" {
  name        = "workzenhr-redis"
  description = "WorkZenHR Redis subnets"
  subnet_ids  = [data.aws_subnet.az_a.id, data.aws_subnet.az_b.id, data.aws_subnet.az_c.id]

  lifecycle {
    prevent_destroy = true
  }
}

resource "aws_security_group" "redis" {
  name        = "workzenhr-redis-sg"
  description = "WorkZenHR Redis"
  vpc_id      = data.aws_vpc.main.id

  ingress {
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

resource "aws_elasticache_replication_group" "redis" {
  replication_group_id = "workzenhr-redis"
  description          = "WorkZenHR BullMQ"
  engine               = "redis"
  engine_version       = "7.0"
  node_type            = "cache.t4g.micro"
  num_cache_clusters   = 1
  port                 = 6379

  parameter_group_name = aws_elasticache_parameter_group.redis7.name
  subnet_group_name    = aws_elasticache_subnet_group.redis.name
  security_group_ids   = [aws_security_group.redis.id]

  automatic_failover_enabled = false
  multi_az_enabled           = false
  at_rest_encryption_enabled = false
  transit_encryption_enabled = true

  snapshot_retention_limit = 7
  snapshot_window          = "04:30-05:30"
  maintenance_window       = "tue:18:30-tue:19:30"

  lifecycle {
    prevent_destroy = true
  }
}

output "vpc_id" {
  description = "Identifier of the created VPC"
  value       = aws_vpc.main.id
}

output "public_subnet_ids" {
  description = "List of public subnet IDs"
  value       = aws_subnet.public[*].id
}

output "private_subnet_ids" {
  description = "List of private subnet IDs where ECS tasks run"
  value       = aws_subnet.private[*].id
}

output "alb_dns_name" {
  description = "Public DNS name of the Application Load Balancer"
  value       = aws_lb.main.dns_name
}

output "alb_zone_id" {
  description = "Canonical hosted zone ID of the Application Load Balancer (for Route 53 Alias records)"
  value       = aws_lb.main.zone_id
}

output "supabase_database_url_note" {
  description = "Database is hosted on Supabase (not RDS). Set supabase_database_url variable to your Supabase connection string."
  value       = "Supabase PostgreSQL (external) — configure via supabase_database_url variable"
}

output "s3_documents_bucket_name" {
  description = "Name of the S3 bucket provisioned for tenant document and payslip storage"
  value       = aws_s3_bucket.documents.id
}

output "s3_documents_bucket_arn" {
  description = "ARN of the S3 documents bucket"
  value       = aws_s3_bucket.documents.arn
}

output "ecs_cluster_name" {
  description = "Name of the ECS Fargate cluster"
  value       = aws_ecs_cluster.main.name
}

output "ecs_service_name" {
  description = "Name of the ECS Fargate service running WorkZenHR"
  value       = aws_ecs_service.web.name
}

# WorkZenHR Terraform Infrastructure (AWS)

Production-ready AWS infrastructure for WorkZenHR multi-tenant HRMS using HashiCorp Terraform.

## Architecture

```
                          Internet / Clients
                                  │
                 ┌────────────────┴────────────────┐
                 │  Route 53 (*.workzenhr.in)      │
                 └────────────────┬────────────────┘
                                  ▼
                 ┌─────────────────────────────────┐
                 │    Application Load Balancer    │
                 │    - Port 80 (HTTP -> HTTPS)    │
                 │    - Port 443 (SSL Termination) │
                 │    - Wildcard Subdomain Rule    │
                 └────────────────┬────────────────┘
                                  │
                 ┌────────────────┴────────────────┐
                 │       Public Subnets (x2 AZ)    │
                 │       NAT Gateway (EIP)         │
                 └────────────────┬────────────────┘
                                  │
                 ┌────────────────┴────────────────┐
                 │       Private Subnets (x2 AZ)   │
                 │  ECS Fargate (workzenhr/web)    │
                 │  - Auto-scaling containers      │
                 │  - IAM Task Role for S3         │
                 └──────────────┬───┬──────────────┘
                                │   │
       Database Subnets (x2 AZ) │   │ S3 Document Storage
                                ▼   ▼
       ┌──────────────────────────┐   ┌──────────────────────────┐
       │   Amazon RDS PostgreSQL  │   │     Amazon S3 Bucket     │
       │   - Engine 16.1 (gp3)    │   │  - Payslips & Documents  │
       │   - Automated Snapshots  │   │  - Server-Side AES256    │
       │   - Storage Auto-scale   │   │  - Versioning Enabled    │
       └──────────────────────────┘   └──────────────────────────┘
```

## Provisioned AWS Resources

- **VPC & Networking**: Dedicated VPC with 2 public subnets, 2 private subnets, 2 database subnets across 2 Availability Zones (`ap-south-1a`, `ap-south-1b`), Internet Gateway, NAT Gateway with Elastic IP, and route table associations.
- **Security Groups**: Principle of least privilege:
  - ALB SG allows inbound 80/443 from `0.0.0.0/0`.
  - ECS SG allows inbound port 3000 only from ALB SG.
  - RDS SG allows inbound port 5432 only from ECS SG.
- **RDS PostgreSQL 16**: Managed PostgreSQL instance in dedicated isolated database subnets with storage auto-scaling and automated backups.
- **ECS Fargate**: Managed serverless container cluster with CloudWatch logs, task execution roles, and IAM task policies.
- **Application Load Balancer**: Multi-AZ ALB with HTTP/HTTPS listeners and **wildcard host header routing** for `*.workzenhr.in` and `workzenhr.in`.
- **S3 Bucket**: Encrypted (AES256), versioned S3 bucket with all public access strictly blocked, used for tenant resumes, documents, and payslips.

---

## Prerequisites

1. [Terraform CLI](https://developer.hashicorp.com/terraform/downloads) (version `>= 1.5.0`)
2. [AWS CLI](https://aws.amazon.com/cli/) configured with valid AWS credentials (`aws configure`)
3. An ACM certificate for `workzenhr.in` and `*.workzenhr.in` (if using HTTPS)

---

## Deployment Steps

### 1. Initialize Working Directory
```bash
cd infra/terraform
terraform init
```

### 2. Configure Variables
Copy the example variables file:
```bash
cp terraform.tfvars.example terraform.tfvars
```
Edit `terraform.tfvars` with your specific settings (passwords, ECR image URL, ACM certificate ARN, domain name).

### 3. Review Execution Plan
```bash
terraform plan
```

### 4. Apply Infrastructure
```bash
terraform apply
```

### 5. Configure DNS
After Terraform completes, note the `alb_dns_name` output:
In Route 53 or your DNS registrar, create:
- An **A (Alias)** or **CNAME** record for `workzenhr.in` -> `alb_dns_name`
- A wildcard **A (Alias)** or **CNAME** record for `*.workzenhr.in` -> `alb_dns_name`

---

## Destroy Infrastructure

To tear down all resources and stop incurring AWS charges:
```bash
terraform destroy
```

terraform {
  # New key: the legacy workzenhr/prod.tfstate is reference-only and must
  # never be written by this root.
  backend "s3" {
    bucket         = "workzenhr-tfstate-040356032709"
    key            = "workzenhr/prod-v2.tfstate"
    region         = "ap-south-1"
    dynamodb_table = "workzenhr-tf-lock"
    encrypt        = true
  }
}

variable "aws_region" {
  description = "The AWS region to deploy TrustAuth infrastructure"
  type        = string
  default     = "us-east-1"
}

variable "environment" {
  description = "Environment name (e.g., prod, staging)"
  type        = string
  default     = "prod"
}

variable "db_master_username" {
  description = "Master username for Aurora PostgreSQL"
  type        = string
  default     = "trustauth_master"
}

variable "db_master_password" {
  description = "Master password for Aurora PostgreSQL (Should be set via TF_VAR or AWS Secrets Manager)"
  type        = string
  sensitive   = true
}

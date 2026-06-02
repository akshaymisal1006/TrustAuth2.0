# Amazon Aurora PostgreSQL Serverless v2 Cluster
# This represents the highly available, auto-scaling Master Database for TrustAuth

resource "aws_rds_cluster" "trustauth_aurora" {
  cluster_identifier      = "trustauth-aurora-cluster-${var.environment}"
  engine                  = "aurora-postgresql"
  engine_mode             = "provisioned"
  engine_version          = "15.3"
  database_name           = "trustauth_master"
  master_username         = var.db_master_username
  master_password         = var.db_master_password
  backup_retention_period = 7
  preferred_backup_window = "02:00-03:00"
  vpc_security_group_ids  = [aws_security_group.trustauth_internal.id]
  skip_final_snapshot     = true # For demo purposes only; set false in real production

  serverlessv2_scaling_configuration {
    max_capacity = 16.0
    min_capacity = 0.5
  }
}

resource "aws_rds_cluster_instance" "trustauth_aurora_instance" {
  cluster_identifier = aws_rds_cluster.trustauth_aurora.id
  instance_class     = "db.serverless"
  engine             = aws_rds_cluster.trustauth_aurora.engine
  engine_version     = aws_rds_cluster.trustauth_aurora.engine_version
}

output "aurora_endpoint" {
  value = aws_rds_cluster.trustauth_aurora.endpoint
}

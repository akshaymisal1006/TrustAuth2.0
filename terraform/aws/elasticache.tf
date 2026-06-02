# Amazon ElastiCache (Redis) Cluster
# Used for TrustAuth rate limiting, MFA challenge caching, and fast session lookups

resource "aws_elasticache_subnet_group" "trustauth_redis_subnet" {
  name       = "trustauth-redis-subnet-${var.environment}"
  subnet_ids = data.aws_subnets.default.ids
}

resource "aws_elasticache_replication_group" "trustauth_redis" {
  replication_group_id          = "trustauth-redis-${var.environment}"
  description                   = "TrustAuth ElastiCache Redis cluster"
  node_type                     = "cache.t4g.micro"
  port                          = 6379
  parameter_group_name          = "default.redis7.cluster.on"
  automatic_failover_enabled    = true
  multi_az_enabled              = true
  num_node_groups               = 2
  replicas_per_node_group       = 1
  subnet_group_name             = aws_elasticache_subnet_group.trustauth_redis_subnet.name
  security_group_ids            = [aws_security_group.trustauth_internal.id]
  at_rest_encryption_enabled    = true
  transit_encryption_enabled    = true
}

output "redis_endpoint" {
  value = aws_elasticache_replication_group.trustauth_redis.configuration_endpoint_address
}

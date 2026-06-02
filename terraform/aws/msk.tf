# Amazon Managed Streaming for Apache Kafka (MSK)
# Used for processing asynchronous audit events and outbox messages

resource "aws_msk_cluster" "trustauth_kafka" {
  cluster_name           = "trustauth-kafka-${var.environment}"
  kafka_version          = "3.5.1"
  number_of_broker_nodes = 3

  broker_node_group_info {
    instance_type   = "kafka.t3.small"
    client_subnets  = slice(data.aws_subnets.default.ids, 0, 3) # Requires at least 3 subnets in different AZs
    security_groups = [aws_security_group.trustauth_internal.id]
    
    storage_info {
      ebs_storage_info {
        volume_size = 50
      }
    }
  }

  client_authentication {
    sasl {
      iam = true
    }
  }

  encryption_info {
    encryption_in_transit {
      client_broker = "TLS"
      in_cluster    = true
    }
  }
}

output "kafka_bootstrap_servers_iam" {
  value = aws_msk_cluster.trustauth_kafka.bootstrap_brokers_sasl_iam
}

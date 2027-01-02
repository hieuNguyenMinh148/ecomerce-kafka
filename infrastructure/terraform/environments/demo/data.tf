# Data stores (7.2.2). PostgreSQL is RDS; Redis and Kafka are single containers, their data dies with the task.

locals {
  db_services = ["user", "product", "inventory", "order", "orchestrator", "payment", "shipping", "notification"]

  # Keys follow the ECR repository names.
  apps = [
    "api-gateway", "user-service", "product-service", "inventory-service", "cart-service",
    "order-service", "payment-service", "shipping-service", "notification-service", "order-orchestrator",
  ]
  redis_clients = ["api-gateway", "user-service", "product-service", "cart-service"]
  kafka_clients = [for a in local.apps : a if !contains(["api-gateway", "cart-service"], a)]
  db_clients    = local.kafka_clients
}

# ---- Security groups (ADR-014). Service-to-service rules come with the services in 7.2.3.

resource "aws_security_group" "app" {
  for_each = toset(local.apps)
  name     = "ecommerce-${each.key}"
  vpc_id   = aws_vpc.main.id
}

resource "aws_security_group" "store" {
  for_each = toset(["postgres", "redis", "kafka", "ops"])
  name     = "ecommerce-${each.key}"
  vpc_id   = aws_vpc.main.id
}

resource "aws_vpc_security_group_egress_rule" "all" {
  for_each = merge(
    { for k, g in aws_security_group.app : k => g.id },
    { for k, g in aws_security_group.store : k => g.id },
  )
  security_group_id = each.value
  ip_protocol       = "-1"
  cidr_ipv4         = "0.0.0.0/0"
}

resource "aws_vpc_security_group_ingress_rule" "postgres" {
  for_each                     = merge({ for a in local.db_clients : a => aws_security_group.app[a].id }, { ops = aws_security_group.store["ops"].id })
  security_group_id            = aws_security_group.store["postgres"].id
  referenced_security_group_id = each.value
  ip_protocol                  = "tcp"
  from_port                    = 5432
  to_port                      = 5432
}

resource "aws_vpc_security_group_ingress_rule" "redis" {
  for_each                     = toset(local.redis_clients)
  security_group_id            = aws_security_group.store["redis"].id
  referenced_security_group_id = aws_security_group.app[each.key].id
  ip_protocol                  = "tcp"
  from_port                    = 6379
  to_port                      = 6379
}

resource "aws_vpc_security_group_ingress_rule" "kafka" {
  for_each                     = merge({ for a in local.kafka_clients : a => aws_security_group.app[a].id }, { ops = aws_security_group.store["ops"].id })
  security_group_id            = aws_security_group.store["kafka"].id
  referenced_security_group_id = each.value
  ip_protocol                  = "tcp"
  from_port                    = 9092
  to_port                      = 9092
}

# ---- Secrets (generated; they are also in the Terraform state, keep that file private)

resource "random_password" "db_service" {
  for_each = toset(local.db_services)
  length   = 32
  special  = false
}

resource "random_password" "redis" {
  length  = 32
  special = false
}

resource "aws_ssm_parameter" "db_service" {
  for_each = toset(local.db_services)
  name     = "/ecommerce/db/${each.key}"
  type     = "SecureString"
  value    = random_password.db_service[each.key].result
}

resource "aws_ssm_parameter" "redis" {
  name  = "/ecommerce/redis"
  type  = "SecureString"
  value = random_password.redis.result
}

# ---- PostgreSQL

resource "aws_db_subnet_group" "main" {
  name       = "ecommerce"
  subnet_ids = aws_subnet.private[*].id
}

# Small instance: 7.2.3 must cap each service's connection pool (8 services x the default 10 is too many).
resource "aws_db_instance" "postgres" {
  identifier                  = "ecommerce"
  engine                      = "postgres"
  engine_version              = "16"
  instance_class              = "db.t4g.micro"
  allocated_storage           = 20
  storage_encrypted           = true
  username                    = "dbadmin"
  manage_master_user_password = true
  db_subnet_group_name        = aws_db_subnet_group.main.name
  vpc_security_group_ids      = [aws_security_group.store["postgres"].id]
  publicly_accessible         = false
  backup_retention_period     = 0
  skip_final_snapshot         = true
  apply_immediately           = true
}

# ---- ECS cluster, internal DNS, logs, execution role

resource "aws_ecs_cluster" "main" {
  name = "ecommerce"
}

resource "aws_service_discovery_private_dns_namespace" "main" {
  name = "ecommerce.local"
  vpc  = aws_vpc.main.id
}

resource "aws_cloudwatch_log_group" "main" {
  name              = "/ecommerce/demo"
  retention_in_days = 3
}

resource "aws_iam_role" "execution" {
  name = "ecommerce-ecs-execution"
  assume_role_policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [{ Effect = "Allow", Action = "sts:AssumeRole", Principal = { Service = "ecs-tasks.amazonaws.com" } }]
  })
}

resource "aws_iam_role_policy_attachment" "execution" {
  role       = aws_iam_role.execution.name
  policy_arn = "arn:aws:iam::aws:policy/service-role/AmazonECSTaskExecutionRolePolicy"
}

resource "aws_iam_role_policy" "secrets" {
  name = "read-secrets"
  role = aws_iam_role.execution.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = "ssm:GetParameters",
      Resource = concat([for p in aws_ssm_parameter.db_service : p.arn], [aws_ssm_parameter.redis.arn]) },
      { Effect = "Allow", Action = "secretsmanager:GetSecretValue",
      Resource = aws_db_instance.postgres.master_user_secret[0].secret_arn },
    ]
  })
}

# ---- Task definitions: Redis, Kafka and two one-off jobs

locals {
  logs = { for n in ["redis", "kafka", "db-init", "topic-init"] : n => {
    logDriver = "awslogs"
    options = {
      "awslogs-group"         = aws_cloudwatch_log_group.main.name
      "awslogs-region"        = var.region
      "awslogs-stream-prefix" = n
    }
  } }

  tasks = {
    redis = {
      cpu = 256, memory = 512
      container = {
        image        = "public.ecr.aws/docker/library/redis:7-alpine"
        command      = ["sh", "-c", "exec redis-server --requirepass \"$REDIS_PASSWORD\" --appendonly no"]
        portMappings = [{ containerPort = 6379 }]
        secrets      = [{ name = "REDIS_PASSWORD", valueFrom = aws_ssm_parameter.redis.arn }]
      }
    }
    kafka = {
      cpu = 512, memory = 2048
      container = {
        image        = "apache/kafka:3.9.0"
        portMappings = [{ containerPort = 9092 }]
        environment = [for k, v in {
          KAFKA_NODE_ID                                  = "1"
          KAFKA_PROCESS_ROLES                            = "broker,controller"
          KAFKA_CONTROLLER_QUORUM_VOTERS                 = "1@localhost:9093"
          KAFKA_LISTENERS                                = "PLAINTEXT://:9092,CONTROLLER://:9093"
          KAFKA_ADVERTISED_LISTENERS                     = "PLAINTEXT://kafka.ecommerce.local:9092"
          KAFKA_LISTENER_SECURITY_PROTOCOL_MAP           = "CONTROLLER:PLAINTEXT,PLAINTEXT:PLAINTEXT"
          KAFKA_INTER_BROKER_LISTENER_NAME               = "PLAINTEXT"
          KAFKA_CONTROLLER_LISTENER_NAMES                = "CONTROLLER"
          KAFKA_AUTO_CREATE_TOPICS_ENABLE                = "false"
          KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR         = "1"
          KAFKA_TRANSACTION_STATE_LOG_REPLICATION_FACTOR = "1"
          KAFKA_TRANSACTION_STATE_LOG_MIN_ISR            = "1"
          KAFKA_HEAP_OPTS                                = "-Xms512m -Xmx1g"
        } : { name = k, value = v }]
      }
    }
    db-init = {
      cpu = 256, memory = 512
      container = {
        image       = "public.ecr.aws/docker/library/postgres:16-alpine"
        command     = ["sh", "-c", replace(file("${path.module}/db-init.sh"), "\r\n", "\n")]
        environment = [{ name = "PGHOST", value = aws_db_instance.postgres.address }, { name = "PGDATABASE", value = "postgres" }]
        secrets = concat(
          [
            { name = "PGUSER", valueFrom = "${aws_db_instance.postgres.master_user_secret[0].secret_arn}:username::" },
            { name = "PGPASSWORD", valueFrom = "${aws_db_instance.postgres.master_user_secret[0].secret_arn}:password::" },
          ],
          [for s in local.db_services : { name = "PW_${s}", valueFrom = aws_ssm_parameter.db_service[s].arn }],
        )
      }
    }
    topic-init = {
      cpu = 256, memory = 1024
      container = {
        image       = "apache/kafka:3.9.0"
        entryPoint  = ["bash", "-c"]
        # The task may start before the broker answers, so wait for it first.
        command = [join("\n", ["for i in $(seq 30); do /opt/kafka/bin/kafka-topics.sh --bootstrap-server $KAFKA_BOOTSTRAP --list && break; sleep 5; done", replace(file("${path.module}/../../../kafka/create-topics.sh"), "\r\n", "\n")])]
        environment = [{ name = "KAFKA_BOOTSTRAP", value = "kafka.ecommerce.local:9092" }]
      }
    }
  }
}

resource "aws_ecs_task_definition" "data" {
  for_each                 = local.tasks
  family                   = "ecommerce-${each.key}"
  requires_compatibilities = ["FARGATE"]
  network_mode             = "awsvpc"
  cpu                      = each.value.cpu
  memory                   = each.value.memory
  execution_role_arn       = aws_iam_role.execution.arn
  container_definitions = jsonencode([merge(each.value.container, {
    name             = each.key
    essential        = true
    logConfiguration = local.logs[each.key]
  })])
}

resource "aws_service_discovery_service" "data" {
  for_each      = toset(["redis", "kafka"])
  name          = each.key
  force_destroy = true
  dns_config {
    namespace_id = aws_service_discovery_private_dns_namespace.main.id
    dns_records {
      type = "A"
      ttl  = 10
    }
  }
}

resource "aws_ecs_service" "data" {
  for_each        = toset(["redis", "kafka"])
  name            = each.key
  cluster         = aws_ecs_cluster.main.id
  task_definition = aws_ecs_task_definition.data[each.key].arn
  desired_count   = 1
  launch_type     = "FARGATE"

  network_configuration {
    subnets         = aws_subnet.private[*].id
    security_groups = [aws_security_group.store[each.key].id]
  }
  service_registries {
    registry_arn = aws_service_discovery_service.data[each.key].arn
  }
  depends_on = [aws_nat_gateway.main, aws_route_table_association.private, aws_iam_role_policy.secrets]
}

output "cluster_name" {
  value = aws_ecs_cluster.main.name
}

output "ops_security_group_id" {
  value = aws_security_group.store["ops"].id
}

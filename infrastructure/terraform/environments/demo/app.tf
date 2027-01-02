# The ten services and the load balancer (7.2.3). Needs images in ECR.

variable "allowed_cidr" {
  type        = string
  description = "Who may reach the load balancer, normally <your public IP>/32. HTTP is not encrypted."
  validation {
    condition     = can(cidrhost(var.allowed_cidr, 0)) && var.allowed_cidr != "0.0.0.0/0"
    error_message = "Give a CIDR such as 203.0.113.7/32, not the whole internet."
  }
}

variable "admin_email" {
  type        = string
  description = "First administrator account"
}

variable "app_count" {
  type        = number
  default     = 0
  description = "Tasks per service. Keep 0 until scripts/aws-init.ps1 has created the databases."
}

variable "image_tag" {
  type    = string
  default = "latest"
}

locals {
  ports = {
    "api-gateway"          = 8080
    "user-service"         = 8081
    "product-service"      = 8082
    "inventory-service"    = 8083
    "cart-service"         = 8084
    "order-service"        = 8085
    "payment-service"      = 8086
    "shipping-service"     = 8087
    "notification-service" = 8088
    "order-orchestrator"   = 8089
  }
  backends = [for a in local.apps : a if a != "api-gateway"]
  url      = { for a, p in local.ports : a => "http://${a}.ecommerce.local:${p}" }
  issuer   = "http://user-service.ecommerce.local:8081"

  db_of = {
    "user-service"         = "user"
    "product-service"      = "product"
    "inventory-service"    = "inventory"
    "order-service"        = "order"
    "payment-service"      = "payment"
    "shipping-service"     = "shipping"
    "notification-service" = "notification"
    "order-orchestrator"   = "orchestrator"
  }

  # Who calls whom (ADR-014), as "target<source".
  calls = toset(concat(
    [for a in local.backends : "${a}<api-gateway"],
    [for a in local.apps : "user-service<${a}" if !contains(["user-service", "api-gateway"], a)],
    ["product-service<cart-service", "product-service<order-service", "shipping-service<order-service"],
  ))

  app_env = { for a in local.apps : a => merge(
    {
      SPRING_PROFILES_ACTIVE       = "prod"
      APP_ENV                      = "prod"
      JWT_JWKS_URI                 = "${local.issuer}/.well-known/jwks.json"
      TRACING_SAMPLING_PROBABILITY = "0" # no trace collector in this environment
    },
    contains(local.kafka_clients, a) ? { KAFKA_BOOTSTRAP_SERVERS = "kafka.ecommerce.local:9092" } : {},
    contains(local.redis_clients, a) ? { REDIS_HOST = "redis.ecommerce.local" } : {},
    contains(keys(local.db_of), a) ? {
      DB_URL                                = "jdbc:postgresql://${aws_db_instance.postgres.address}:5432/${lookup(local.db_of, a, "")}_db"
      DB_USERNAME                           = "${lookup(local.db_of, a, "")}_svc"
      SPRING_DATASOURCE_HIKARI_MAXIMUMPOOLSIZE = "5"
    } : {},
    a == "api-gateway" ? {
      FORWARD_HEADERS_STRATEGY = "framework" # behind the ALB
      JWT_ISSUER               = local.issuer
      USER_SERVICE_URL         = local.url["user-service"]
      PRODUCT_SERVICE_URL      = local.url["product-service"]
      INVENTORY_SERVICE_URL    = local.url["inventory-service"]
      CART_SERVICE_URL         = local.url["cart-service"]
      ORDER_SERVICE_URL        = local.url["order-service"]
      PAYMENT_SERVICE_URL      = local.url["payment-service"]
      SHIPPING_SERVICE_URL     = local.url["shipping-service"]
      NOTIFICATION_SERVICE_URL = local.url["notification-service"]
      ORCHESTRATOR_URL         = local.url["order-orchestrator"]
    } : {},
    a == "user-service" ? { JWT_ISSUER = local.issuer, BOOTSTRAP_ADMIN_EMAIL = var.admin_email } : {},
    a == "cart-service" ? { PRODUCT_SERVICE_URL = local.url["product-service"] } : {},
    a == "order-service" ? {
      PRODUCT_SERVICE_URL  = local.url["product-service"]
      SHIPPING_SERVICE_URL = local.url["shipping-service"]
    } : {},
  ) }

  app_secrets = { for a in local.apps : a => merge(
    contains(local.redis_clients, a) ? { REDIS_PASSWORD = aws_ssm_parameter.redis.arn } : {},
    contains(keys(local.db_of), a) ? { DB_PASSWORD = aws_ssm_parameter.db_service[lookup(local.db_of, a, "user")].arn } : {},
    a == "user-service" ? {
      JWT_PRIVATE_KEY          = aws_ssm_parameter.app["jwt-private-key"].arn
      BOOTSTRAP_ADMIN_PASSWORD = aws_ssm_parameter.app["admin-password"].arn
    } : {},
    a == "payment-service" ? { PAYMENT_WEBHOOK_SECRET = aws_ssm_parameter.app["webhook-secret"].arn } : {},
  ) }
}

# ---- Secrets

resource "tls_private_key" "jwt" {
  algorithm = "RSA"
  rsa_bits  = 2048
}

resource "random_password" "admin" {
  length      = 20
  special     = false
  min_lower   = 1
  min_upper   = 1
  min_numeric = 1
}

resource "random_password" "webhook" {
  length  = 48
  special = false
}

resource "aws_ssm_parameter" "app" {
  for_each = toset(["jwt-private-key", "admin-password", "webhook-secret"])
  name     = "/ecommerce/app/${each.key}"
  type     = "SecureString"
  value = {
    "jwt-private-key" = tls_private_key.jwt.private_key_pem_pkcs8
    "admin-password"  = random_password.admin.result
    "webhook-secret"  = random_password.webhook.result
  }[each.key]
}

resource "aws_iam_role_policy" "app_secrets" {
  name = "read-app-secrets"
  role = aws_iam_role.execution.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{ Effect = "Allow", Action = "ssm:GetParameters",
    Resource = [for p in aws_ssm_parameter.app : p.arn] }]
  })
}

# ---- Load balancer

resource "aws_security_group" "alb" {
  name   = "ecommerce-alb"
  vpc_id = aws_vpc.main.id
}

resource "aws_vpc_security_group_ingress_rule" "alb" {
  security_group_id = aws_security_group.alb.id
  cidr_ipv4         = var.allowed_cidr
  ip_protocol       = "tcp"
  from_port         = 80
  to_port           = 80
}

resource "aws_vpc_security_group_egress_rule" "alb" {
  security_group_id            = aws_security_group.alb.id
  referenced_security_group_id = aws_security_group.app["api-gateway"].id
  ip_protocol                  = "tcp"
  from_port                    = 8080
  to_port                      = 8080
}

resource "aws_vpc_security_group_ingress_rule" "gateway_from_alb" {
  security_group_id            = aws_security_group.app["api-gateway"].id
  referenced_security_group_id = aws_security_group.alb.id
  ip_protocol                  = "tcp"
  from_port                    = 8080
  to_port                      = 8080
}

resource "aws_vpc_security_group_ingress_rule" "calls" {
  for_each                     = local.calls
  security_group_id            = aws_security_group.app[split("<", each.key)[0]].id
  referenced_security_group_id = aws_security_group.app[split("<", each.key)[1]].id
  ip_protocol                  = "tcp"
  from_port                    = local.ports[split("<", each.key)[0]]
  to_port                      = local.ports[split("<", each.key)[0]]
}

resource "aws_lb" "main" {
  name               = "ecommerce"
  load_balancer_type = "application"
  subnets            = aws_subnet.public[*].id
  security_groups    = [aws_security_group.alb.id]
}

resource "aws_lb_target_group" "gateway" {
  name                 = "ecommerce-gateway"
  port                 = 8080
  protocol             = "HTTP"
  target_type          = "ip"
  vpc_id               = aws_vpc.main.id
  deregistration_delay = 30
  health_check {
    path     = "/actuator/health"
    matcher  = "200"
    interval = 30
  }
}

resource "aws_lb_listener" "http" {
  load_balancer_arn = aws_lb.main.arn
  port              = 80
  protocol          = "HTTP"
  default_action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.gateway.arn
  }
}

# ---- Services

data "aws_ecr_repository" "app" {
  for_each = toset(local.apps)
  name     = "ecommerce/${each.key}"
}

resource "aws_ecs_task_definition" "app" {
  for_each                 = toset(local.apps)
  family                   = "ecommerce-${each.key}"
  requires_compatibilities = ["FARGATE"]
  network_mode             = "awsvpc"
  cpu                      = 512
  memory                   = 1024
  execution_role_arn       = aws_iam_role.execution.arn
  container_definitions = jsonencode([{
    name         = each.key
    image        = "${data.aws_ecr_repository.app[each.key].repository_url}:${var.image_tag}"
    essential    = true
    portMappings = [{ containerPort = local.ports[each.key] }]
    environment  = [for k, v in local.app_env[each.key] : { name = k, value = v }]
    secrets      = [for k, v in local.app_secrets[each.key] : { name = k, valueFrom = v }]
    logConfiguration = {
      logDriver = "awslogs"
      options = {
        "awslogs-group"         = aws_cloudwatch_log_group.main.name
        "awslogs-region"        = var.region
        "awslogs-stream-prefix" = each.key
      }
    }
  }])
}

resource "aws_service_discovery_service" "app" {
  for_each      = toset(local.backends)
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

resource "aws_ecs_service" "app" {
  for_each        = toset(local.apps)
  name            = each.key
  cluster         = aws_ecs_cluster.main.id
  task_definition = aws_ecs_task_definition.app[each.key].arn
  desired_count   = var.app_count
  launch_type     = "FARGATE"

  # A release whose tasks keep failing is stopped and the previous one is restored (8.2).
  deployment_circuit_breaker {
    enable   = true
    rollback = true
  }

  health_check_grace_period_seconds = each.key == "api-gateway" ? 240 : null

  network_configuration {
    subnets         = aws_subnet.private[*].id
    security_groups = [aws_security_group.app[each.key].id]
  }

  dynamic "service_registries" {
    for_each = each.key == "api-gateway" ? [] : [1]
    content {
      registry_arn = aws_service_discovery_service.app[each.key].arn
    }
  }

  dynamic "load_balancer" {
    for_each = each.key == "api-gateway" ? [1] : []
    content {
      target_group_arn = aws_lb_target_group.gateway.arn
      container_name   = each.key
      container_port   = 8080
    }
  }

  depends_on = [aws_lb_listener.http, aws_iam_role_policy.secrets, aws_iam_role_policy.app_secrets,
  aws_route_table_association.private]
}

output "url" {
  value = "http://${aws_lb.main.dns_name}"
}

output "admin_password" {
  value     = random_password.admin.result
  sensitive = true
}

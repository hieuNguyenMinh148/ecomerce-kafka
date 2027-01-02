# Long-lived and close to free: budget alerts and image repositories. Apply once, keep between demos.
terraform {
  required_version = ">= 1.6"
  required_providers {
    aws = { source = "hashicorp/aws", version = "~> 6.0" }
  }
}

provider "aws" {
  region = var.region
  default_tags { tags = { project = "ecommerce", stack = "bootstrap" } }
}

variable "region" {
  type    = string
  default = "ap-southeast-1"
}

variable "alert_email" {
  type        = string
  description = "Receives the budget alerts"
}

locals {
  services = [
    "api-gateway", "user-service", "product-service", "inventory-service", "cart-service",
    "order-service", "payment-service", "shipping-service", "notification-service", "order-orchestrator",
  ]
}

resource "aws_budgets_budget" "monthly" {
  name         = "ecommerce-monthly"
  budget_type  = "COST"
  limit_amount = "40"
  limit_unit   = "USD"
  time_unit    = "MONTHLY"

  # Otherwise credits cancel the cost out and the alert never fires while credits are being spent.
  cost_types {
    include_credit = false
    include_refund = false
  }

  dynamic "notification" {
    for_each = [25, 50, 100]
    content {
      comparison_operator        = "GREATER_THAN"
      notification_type          = "ACTUAL"
      threshold                  = notification.value
      threshold_type             = "PERCENTAGE"
      subscriber_email_addresses = [var.alert_email]
    }
  }
}

resource "aws_ecr_repository" "service" {
  for_each     = toset(local.services)
  name         = "ecommerce/${each.key}"
  force_delete = true

  image_scanning_configuration { scan_on_push = true }
}

# Stored images cost money: keep only the last three of each service.
resource "aws_ecr_lifecycle_policy" "service" {
  for_each   = aws_ecr_repository.service
  repository = each.value.name
  policy = jsonencode({
    rules = [{
      rulePriority = 1
      description  = "keep the last 3 images"
      selection    = { tagStatus = "any", countType = "imageCountMoreThan", countNumber = 3 }
      action       = { type = "expire" }
    }]
  })
}

output "repository_urls" {
  value = { for name, repo in aws_ecr_repository.service : name => repo.repository_url }
}

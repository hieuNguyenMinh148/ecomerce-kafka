# CPU target tracking for the services on the busy request paths (7.3.3).
# The other services stay at app_count: each extra task of a database service opens 5 more connections.

variable "autoscaling_max" {
  type        = number
  default     = 3
  description = "Most tasks per autoscaled service. Set to app_count (1) to switch autoscaling off."
}

locals {
  autoscaled = toset(var.app_count > 0 && var.autoscaling_max > var.app_count ? [
    "api-gateway", "product-service", "cart-service", "order-service",
  ] : [])
}

resource "aws_appautoscaling_target" "app" {
  for_each           = local.autoscaled
  service_namespace  = "ecs"
  scalable_dimension = "ecs:service:DesiredCount"
  resource_id        = "service/${aws_ecs_cluster.main.name}/${aws_ecs_service.app[each.key].name}"
  min_capacity       = var.app_count
  max_capacity       = var.autoscaling_max
}

resource "aws_appautoscaling_policy" "cpu" {
  for_each           = local.autoscaled
  name               = "ecommerce-${each.key}-cpu"
  policy_type        = "TargetTrackingScaling"
  service_namespace  = aws_appautoscaling_target.app[each.key].service_namespace
  scalable_dimension = aws_appautoscaling_target.app[each.key].scalable_dimension
  resource_id        = aws_appautoscaling_target.app[each.key].resource_id

  target_tracking_scaling_policy_configuration {
    predefined_metric_specification {
      predefined_metric_type = "ECSServiceAverageCPUUtilization"
    }
    target_value = 60
    # Long enough for a new Spring Boot task to start and take load before the next step.
    scale_out_cooldown = 180
    scale_in_cooldown  = 300
  }
}

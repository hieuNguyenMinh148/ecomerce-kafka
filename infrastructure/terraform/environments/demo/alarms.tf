# CloudWatch alarms (7.3.2). Uses only free AWS metrics plus a few log metrics; Container Insights stays off.
# Alarms are destroyed with the environment, so the email subscription must be confirmed again on each demo.

variable "alarm_email" {
  type        = string
  default     = ""
  description = "Receives alarm emails. Empty: alarms are only visible in the CloudWatch console."
}

resource "aws_sns_topic" "alarms" {
  name = "ecommerce-alarms"
}

resource "aws_sns_topic_subscription" "alarms_email" {
  count     = var.alarm_email == "" ? 0 : 1
  topic_arn = aws_sns_topic.alarms.arn
  protocol  = "email"
  endpoint  = var.alarm_email
}

locals {
  alarm_actions = [aws_sns_topic.alarms.arn]

  # Application services are only watched once they are meant to run (app_count > 0).
  watched_services = toset(concat(["redis", "kafka"], var.app_count > 0 ? local.apps : []))

  # Phrases written by the code. Changing a log message breaks its alarm.
  log_alarms = {
    "saga-needs-review"   = "needs manual review"
    "late-refund-failed"  = "refund of a late payment failed"
    "order-needs-action"  = "needs attention"
    "outbox-publish-fail" = "Failed to publish outbox row"
    "unexpected-error"    = "Unexpected error on"
  }

  # AWS/ApplicationELB and AWS/RDS threshold alarms.
  metric_alarms = {
    "alb-target-5xx" = {
      namespace = "AWS/ApplicationELB", metric = "HTTPCode_Target_5XX_Count", stat = "Sum", threshold = 5
      operator  = "GreaterThanOrEqualToThreshold", periods = 1, missing = "notBreaching"
      dimensions = { LoadBalancer = aws_lb.main.arn_suffix }
    }
    "alb-own-5xx" = {
      namespace = "AWS/ApplicationELB", metric = "HTTPCode_ELB_5XX_Count", stat = "Sum", threshold = 5
      operator  = "GreaterThanOrEqualToThreshold", periods = 1, missing = "notBreaching"
      dimensions = { LoadBalancer = aws_lb.main.arn_suffix }
    }
    "alb-slow-p95" = {
      namespace = "AWS/ApplicationELB", metric = "TargetResponseTime", stat = "p95", threshold = 2
      operator  = "GreaterThanThreshold", periods = 3, missing = "notBreaching"
      dimensions = { LoadBalancer = aws_lb.main.arn_suffix }
    }
    "gateway-unhealthy" = {
      namespace = "AWS/ApplicationELB", metric = "UnHealthyHostCount", stat = "Maximum", threshold = 0
      operator  = "GreaterThanThreshold", periods = 2, missing = "notBreaching"
      dimensions = { LoadBalancer = aws_lb.main.arn_suffix, TargetGroup = aws_lb_target_group.gateway.arn_suffix }
    }
    "db-cpu" = {
      namespace = "AWS/RDS", metric = "CPUUtilization", stat = "Average", threshold = 80
      operator  = "GreaterThanThreshold", periods = 3, missing = "missing"
      dimensions = { DBInstanceIdentifier = aws_db_instance.postgres.identifier }
    }
    "db-connections" = {
      # 8 services x pool 5 = 40 in normal use.
      namespace = "AWS/RDS", metric = "DatabaseConnections", stat = "Maximum", threshold = 60
      operator  = "GreaterThanThreshold", periods = 2, missing = "missing"
      dimensions = { DBInstanceIdentifier = aws_db_instance.postgres.identifier }
    }
    "db-free-storage" = {
      namespace = "AWS/RDS", metric = "FreeStorageSpace", stat = "Minimum", threshold = 2147483648
      operator  = "LessThanThreshold", periods = 1, missing = "missing"
      dimensions = { DBInstanceIdentifier = aws_db_instance.postgres.identifier }
    }
  }
}

# A service with no running task publishes no CPU metric, so missing data means "down".
resource "aws_cloudwatch_metric_alarm" "service_down" {
  for_each            = local.watched_services
  alarm_name          = "ecommerce-${each.key}-down"
  namespace           = "AWS/ECS"
  metric_name         = "CPUUtilization"
  dimensions          = { ClusterName = aws_ecs_cluster.main.name, ServiceName = each.key }
  statistic           = "SampleCount"
  period              = 60
  evaluation_periods  = 5
  comparison_operator = "LessThanThreshold"
  threshold           = 1
  treat_missing_data  = "breaching"
  alarm_actions       = local.alarm_actions
  ok_actions          = local.alarm_actions
  depends_on          = [aws_ecs_service.app, aws_ecs_service.data]
}

resource "aws_cloudwatch_metric_alarm" "service_memory" {
  for_each            = local.watched_services
  alarm_name          = "ecommerce-${each.key}-memory"
  namespace           = "AWS/ECS"
  metric_name         = "MemoryUtilization"
  dimensions          = { ClusterName = aws_ecs_cluster.main.name, ServiceName = each.key }
  statistic           = "Average"
  period              = 60
  evaluation_periods  = 5
  comparison_operator = "GreaterThanThreshold"
  threshold           = 85
  treat_missing_data  = "notBreaching"
  alarm_actions       = local.alarm_actions
}

resource "aws_cloudwatch_metric_alarm" "infra" {
  for_each            = local.metric_alarms
  alarm_name          = "ecommerce-${each.key}"
  namespace           = each.value.namespace
  metric_name         = each.value.metric
  dimensions          = each.value.dimensions
  statistic           = startswith(each.value.stat, "p") ? null : each.value.stat
  extended_statistic  = startswith(each.value.stat, "p") ? each.value.stat : null
  period              = 300
  evaluation_periods  = each.value.periods
  comparison_operator = each.value.operator
  threshold           = each.value.threshold
  treat_missing_data  = each.value.missing
  alarm_actions       = local.alarm_actions
}

resource "aws_cloudwatch_log_metric_filter" "app" {
  for_each       = local.log_alarms
  name           = "ecommerce-${each.key}"
  log_group_name = aws_cloudwatch_log_group.main.name
  pattern        = "\"${each.value}\""

  metric_transformation {
    namespace = "ecommerce"
    name      = each.key
    value     = "1"
  }
}

resource "aws_cloudwatch_metric_alarm" "log" {
  for_each            = local.log_alarms
  alarm_name          = "ecommerce-${each.key}"
  namespace           = "ecommerce"
  metric_name         = each.key
  statistic           = "Sum"
  period              = 300
  evaluation_periods  = 1
  comparison_operator = "GreaterThanOrEqualToThreshold"
  # One unexpected error can be noise; every other phrase needs a person the first time.
  threshold          = each.key == "unexpected-error" ? 5 : 1
  treat_missing_data = "notBreaching"
  alarm_actions      = local.alarm_actions
  depends_on         = [aws_cloudwatch_log_metric_filter.app]
}

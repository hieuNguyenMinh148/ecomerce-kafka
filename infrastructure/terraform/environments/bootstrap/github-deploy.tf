# Lets the deploy workflow roll out new images (8.2). Only jobs in the GitHub environment "demo" can use it.
# It can register task definitions that use the execution role, so whoever may run it can reach the app secrets.

data "aws_caller_identity" "current" {}

resource "aws_iam_role" "deploy" {
  count = var.github_subject == "" ? 0 : 1
  name  = "ecommerce-github-deploy"
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Action    = "sts:AssumeRoleWithWebIdentity"
      Principal = { Federated = aws_iam_openid_connect_provider.github[0].arn }
      Condition = { StringEquals = {
        "token.actions.githubusercontent.com:aud" = "sts.amazonaws.com"
        "token.actions.githubusercontent.com:sub" = replace(var.github_subject, ":ref:refs/heads/main", ":environment:demo")
      } }
    }]
  })

  lifecycle {
    precondition {
      condition     = endswith(var.github_subject, ":ref:refs/heads/main")
      error_message = "github_subject must end with :ref:refs/heads/main, as printed by push-images on main."
    }
  }
}

resource "aws_iam_role_policy" "deploy" {
  count = var.github_subject == "" ? 0 : 1
  name  = "deploy-to-ecs"
  role  = aws_iam_role.deploy[0].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["ecs:DescribeServices", "ecs:UpdateService"],
      Resource = "arn:aws:ecs:${var.region}:${data.aws_caller_identity.current.account_id}:service/ecommerce/*" },
      # These two actions do not support resource restrictions.
      { Effect = "Allow", Action = ["ecs:DescribeTaskDefinition", "ecs:RegisterTaskDefinition"], Resource = "*" },
      { Effect = "Allow", Action = "iam:PassRole",
        Resource  = "arn:aws:iam::${data.aws_caller_identity.current.account_id}:role/ecommerce-ecs-execution"
      Condition = { StringEquals = { "iam:PassedToService" = "ecs-tasks.amazonaws.com" } } },
      { Effect = "Allow", Action = "ecr:DescribeImages", Resource = [for r in aws_ecr_repository.service : r.arn] },
    ]
  })
}

output "deploy_role_arn" {
  value = one(aws_iam_role.deploy[*].arn)
}

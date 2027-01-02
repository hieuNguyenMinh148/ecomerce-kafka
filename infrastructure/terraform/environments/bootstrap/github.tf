# Lets one GitHub repository (branch main) push images, without any stored AWS key.

variable "github_subject" {
  type        = string
  default     = ""
  description = "Exact OIDC subject printed by the push-images workflow. Empty creates nothing."
}

resource "aws_iam_openid_connect_provider" "github" {
  count          = var.github_subject == "" ? 0 : 1
  url            = "https://token.actions.githubusercontent.com"
  client_id_list = ["sts.amazonaws.com"]
}

resource "aws_iam_role" "push_images" {
  count = var.github_subject == "" ? 0 : 1
  name  = "ecommerce-github-push"
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Action    = "sts:AssumeRoleWithWebIdentity"
      Principal = { Federated = aws_iam_openid_connect_provider.github[0].arn }
      Condition = { StringEquals = {
        "token.actions.githubusercontent.com:aud" = "sts.amazonaws.com"
        "token.actions.githubusercontent.com:sub" = var.github_subject
      } }
    }]
  })
}

resource "aws_iam_role_policy" "push_images" {
  count = var.github_subject == "" ? 0 : 1
  name  = "push-to-ecr"
  role  = aws_iam_role.push_images[0].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = "ecr:GetAuthorizationToken", Resource = "*" },
      {
        Effect = "Allow"
        Action = ["ecr:BatchCheckLayerAvailability", "ecr:BatchGetImage", "ecr:InitiateLayerUpload",
        "ecr:UploadLayerPart", "ecr:CompleteLayerUpload", "ecr:PutImage"]
        Resource = [for r in aws_ecr_repository.service : r.arn]
      },
    ]
  })
}

output "push_role_arn" {
  value = one(aws_iam_role.push_images[*].arn)
}

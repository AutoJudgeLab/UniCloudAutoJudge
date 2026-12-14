variable "tenancy_ocid" { type = string }
variable "user_ocid" { type = string }
variable "api_key_fingerprint" { type = string }
variable "api_private_key_path" { type = string }
variable "region" {
  type    = string
  default = "eu-frankfurt-1"
}
variable "compartment_ocid" {
  type        = string
  description = "Compartment for all resources (the tenancy OCID works for a personal account)."
}
variable "ssh_public_key" {
  type        = string
  description = "Public key for the opc user on both VMs."
}
variable "admin_cidr" {
  type        = string
  description = "Only this CIDR may reach SSH (e.g. your public IP/32)."
}
variable "repository_url" {
  type    = string
  default = "https://github.com/AutoJudgeLab/UniCloudAutoJudge.git"
}
variable "repository_ref" {
  type    = string
  default = "main"
}

# Always Free Ampere A1: 4 OCPU and 24 GB in total per tenancy. The defaults split it 2+2.
variable "app_ocpus" {
  type    = number
  default = 2
}
variable "app_memory_gb" {
  type    = number
  default = 12
}
variable "worker_ocpus" {
  type    = number
  default = 2
}
variable "worker_memory_gb" {
  type    = number
  default = 12
}
variable "boot_volume_gb" {
  type        = number
  default     = 50
  description = "Always Free covers 200 GB of block volume in total."
}
variable "image_ocid" {
  type        = string
  default     = ""
  description = "Optional: pin an Ubuntu 24.04 aarch64 image. Empty = newest platform image."
}

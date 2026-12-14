output "app_public_ip" {
  value = oci_core_instance.app.public_ip
}
output "app_private_ip" {
  value = oci_core_instance.app.private_ip
}
output "worker_private_ip" {
  value = oci_core_instance.worker.private_ip
}
output "backup_bucket" {
  value = oci_objectstorage_bucket.backups.name
}
output "s3_compatible_endpoint" {
  value = "https://${data.oci_objectstorage_namespace.ns.namespace}.compat.objectstorage.${var.region}.oraclecloud.com"
}

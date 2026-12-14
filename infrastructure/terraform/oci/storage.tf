data "oci_objectstorage_namespace" "ns" {
  compartment_id = var.tenancy_ocid
}

# Off-host backups (PostgreSQL dumps + MinIO mirror). Always Free: 20 GB Object Storage.
resource "oci_objectstorage_bucket" "backups" {
  compartment_id = var.compartment_ocid
  namespace      = data.oci_objectstorage_namespace.ns.namespace
  name           = "judge-backups"
  access_type    = "NoPublicAccess"
  versioning     = "Enabled"
}

resource "oci_objectstorage_object_lifecycle_policy" "backups" {
  depends_on = [oci_identity_policy.lifecycle]
  namespace = data.oci_objectstorage_namespace.ns.namespace
  bucket    = oci_objectstorage_bucket.backups.name
  rules {
    name        = "expire-old-backups"
    action      = "DELETE"
    is_enabled  = true
    time_amount = 14
    time_unit   = "DAYS"
    target      = "objects"
  }
  rules {
    name        = "expire-old-versions"
    action      = "DELETE"
    is_enabled  = true
    time_amount = 3
    time_unit   = "DAYS"
    target      = "previous-object-versions"
  }
}

# Object lifecycle rules run as the Object Storage service; OCI requires this policy for them.
resource "oci_identity_policy" "lifecycle" {
  compartment_id = var.compartment_ocid
  name           = "judge-backup-lifecycle"
  description    = "Allow Object Storage to expire old Judge backups"
  statements = [
    "Allow service objectstorage-${var.region} to manage object-family in compartment id ${var.compartment_ocid}",
  ]
}

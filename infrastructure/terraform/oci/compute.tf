data "oci_identity_availability_domains" "ads" {
  compartment_id = var.tenancy_ocid
}

data "oci_core_images" "ubuntu_arm" {
  compartment_id           = var.compartment_ocid
  operating_system         = "Canonical Ubuntu"
  operating_system_version = "24.04"
  shape                    = "VM.Standard.A1.Flex"
  sort_by                  = "TIMECREATED"
  sort_order               = "DESC"
}

locals {
  image_id = var.image_ocid != "" ? var.image_ocid : data.oci_core_images.ubuntu_arm.images[0].id
  ad       = data.oci_identity_availability_domains.ads.availability_domains[0].name
}

resource "oci_core_instance" "app" {
  compartment_id      = var.compartment_ocid
  availability_domain = local.ad
  display_name        = "judge-app"
  shape               = "VM.Standard.A1.Flex"
  shape_config {
    ocpus         = var.app_ocpus
    memory_in_gbs = var.app_memory_gb
  }
  source_details {
    source_type             = "image"
    source_id               = local.image_id
    boot_volume_size_in_gbs = var.boot_volume_gb
  }
  create_vnic_details {
    subnet_id        = oci_core_subnet.public.id
    assign_public_ip = true
    hostname_label   = "app"
  }
  metadata = {
    ssh_authorized_keys = var.ssh_public_key
    user_data = base64encode(templatefile("${path.module}/cloud-init.yaml.tftpl", {
      role           = "app"
      repository_url = var.repository_url
      repository_ref = var.repository_ref
    }))
  }
  # Secrets (.env) are copied by the operator after boot; they never enter Terraform state.
}

resource "oci_core_instance" "worker" {
  compartment_id      = var.compartment_ocid
  availability_domain = local.ad
  display_name        = "judge-worker"
  shape               = "VM.Standard.A1.Flex"
  shape_config {
    ocpus         = var.worker_ocpus
    memory_in_gbs = var.worker_memory_gb
  }
  source_details {
    source_type             = "image"
    source_id               = local.image_id
    boot_volume_size_in_gbs = var.boot_volume_gb
  }
  create_vnic_details {
    subnet_id        = oci_core_subnet.public.id
    assign_public_ip = true # outbound image pulls; no inbound rule except SSH from admin_cidr
    hostname_label   = "worker"
  }
  metadata = {
    ssh_authorized_keys = var.ssh_public_key
    user_data = base64encode(templatefile("${path.module}/cloud-init.yaml.tftpl", {
      role           = "worker"
      repository_url = var.repository_url
      repository_ref = var.repository_ref
    }))
  }
}

resource "oci_core_vcn" "judge" {
  compartment_id = var.compartment_ocid
  cidr_blocks    = ["10.30.0.0/16"]
  display_name   = "judge-vcn"
  dns_label      = "judge"
}

resource "oci_core_internet_gateway" "judge" {
  compartment_id = var.compartment_ocid
  vcn_id         = oci_core_vcn.judge.id
  display_name   = "judge-igw"
  enabled        = true
}

resource "oci_core_route_table" "public" {
  compartment_id = var.compartment_ocid
  vcn_id         = oci_core_vcn.judge.id
  display_name   = "judge-public-rt"
  route_rules {
    destination       = "0.0.0.0/0"
    destination_type  = "CIDR_BLOCK"
    network_entity_id = oci_core_internet_gateway.judge.id
  }
}

# App host: HTTPS for everyone, SSH for the admin, Redis/API/metrics only from inside the VCN.
resource "oci_core_security_list" "app" {
  compartment_id = var.compartment_ocid
  vcn_id         = oci_core_vcn.judge.id
  display_name   = "judge-app-sl"

  egress_security_rules {
    destination = "0.0.0.0/0"
    protocol    = "all"
  }

  dynamic "ingress_security_rules" {
    for_each = { http = 80, https = 443 }
    content {
      source   = "0.0.0.0/0"
      protocol = "6"
      tcp_options {
        min = ingress_security_rules.value
        max = ingress_security_rules.value
      }
    }
  }
  ingress_security_rules {
    source   = "0.0.0.0/0"
    protocol = "17" # HTTP/3
    udp_options {
      min = 443
      max = 443
    }
  }
  ingress_security_rules {
    source   = var.admin_cidr
    protocol = "6"
    tcp_options {
      min = 22
      max = 22
    }
  }
  # Redis (6379), private worker API (8081) and worker metrics (9461-9469) inside the VCN only.
  dynamic "ingress_security_rules" {
    for_each = { redis = [6379, 6379], api = [8081, 8081], metrics = [9461, 9469] }
    content {
      source   = "10.30.0.0/16"
      protocol = "6"
      tcp_options {
        min = ingress_security_rules.value[0]
        max = ingress_security_rules.value[1]
      }
    }
  }
}

resource "oci_core_subnet" "public" {
  compartment_id    = var.compartment_ocid
  vcn_id            = oci_core_vcn.judge.id
  cidr_block        = "10.30.1.0/24"
  display_name      = "judge-public"
  dns_label         = "pub"
  route_table_id    = oci_core_route_table.public.id
  security_list_ids = [oci_core_security_list.app.id]
}

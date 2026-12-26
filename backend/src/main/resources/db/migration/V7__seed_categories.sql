ALTER TABLE categories ADD COLUMN icon VARCHAR(16);

INSERT INTO categories (name, slug, icon, requires_verification)
VALUES ('Healthcare', 'healthcare', '🩺', true)
ON CONFLICT (slug) DO UPDATE SET icon = EXCLUDED.icon;

INSERT INTO categories (parent_id, name, slug, requires_verification)
SELECT p.id, c.name, c.slug, p.requires_verification
FROM categories p, (VALUES
  ('Doctor', 'doctor'),
  ('Dentist', 'dentist'),
  ('Physiotherapist', 'physiotherapist'),
  ('Eye Specialist', 'eye-specialist'),
  ('Veterinary Doctor', 'veterinary-doctor'),
  ('Other Healthcare Professional', 'other-healthcare-professional')
) AS c(name, slug)
WHERE p.slug = 'healthcare'
ON CONFLICT (slug) DO NOTHING;

INSERT INTO categories (name, slug, icon, requires_verification)
VALUES ('Real Estate', 'real-estate', '🏠', false)
ON CONFLICT (slug) DO UPDATE SET icon = EXCLUDED.icon;

INSERT INTO categories (parent_id, name, slug, requires_verification)
SELECT p.id, c.name, c.slug, p.requires_verification
FROM categories p, (VALUES
  ('Real Estate Agent', 'real-estate-agent'),
  ('Property Consultant', 'property-consultant'),
  ('Property Dealer', 'property-dealer'),
  ('Builder / Developer', 'builder-developer'),
  ('Rental Property Manager', 'rental-property-manager')
) AS c(name, slug)
WHERE p.slug = 'real-estate'
ON CONFLICT (slug) DO NOTHING;

INSERT INTO categories (name, slug, icon, requires_verification)
VALUES ('Salon & Beauty', 'salon-beauty', '💇', false)
ON CONFLICT (slug) DO UPDATE SET icon = EXCLUDED.icon;

INSERT INTO categories (name, slug, icon, requires_verification)
VALUES ('Legal Services', 'legal-services', '⚖️', true)
ON CONFLICT (slug) DO UPDATE SET icon = EXCLUDED.icon;

INSERT INTO categories (name, slug, icon, requires_verification)
VALUES ('Education', 'education', '📚', false)
ON CONFLICT (slug) DO UPDATE SET icon = EXCLUDED.icon;

INSERT INTO categories (name, slug, icon, requires_verification)
VALUES ('Consulting', 'consulting', '💼', false)
ON CONFLICT (slug) DO UPDATE SET icon = EXCLUDED.icon;

INSERT INTO categories (name, slug, icon, requires_verification)
VALUES ('Automobile', 'automobile', '🚗', false)
ON CONFLICT (slug) DO UPDATE SET icon = EXCLUDED.icon;

INSERT INTO categories (name, slug, icon, requires_verification)
VALUES ('Business Services', 'business-services', '🏢', false)
ON CONFLICT (slug) DO UPDATE SET icon = EXCLUDED.icon;

INSERT INTO categories (name, slug, icon, requires_verification)
VALUES ('Fitness', 'fitness', '🏋️', false)
ON CONFLICT (slug) DO UPDATE SET icon = EXCLUDED.icon;

INSERT INTO categories (name, slug, icon, requires_verification)
VALUES ('Other Services', 'other-services', '📦', false)
ON CONFLICT (slug) DO UPDATE SET icon = EXCLUDED.icon;